# Figure-ERP Server（手办管家后端）

手办管理平台的后端服务，独立于根目录的 Vue 前端。

## 技术选型

| 项 | 选型 | 说明 |
|---|---|---|
| JDK | 21（本机 JDK 24 编译，产物可在 21+ 运行） | Spring Boot 4 最低要求 17，选 21 是当前的长期支持版本 |
| 框架 | **Spring Boot 4.1.2** | 2026-10 的最新 GA。Spring Boot 3.x 已结束 OSS 支持，新项目不建议再用 |
| Web | Spring MVC（`spring-boot-starter-webmvc`） | Boot 4 把原来的 `-web` 改名成 `-webmvc` |
| ORM | MyBatis-Plus 3.5.18（boot4 starter） | 国内生态成熟，CRUD 与分页开箱即用 |
| 数据库 | MySQL 8（Connector/J） | 连接串带 `serverTimezone`、`allowPublicKeyRetrieval` |
| 参数校验 | spring-boot-starter-validation | Jakarta Validation |
| 接口文档 | springdoc-openapi 3.2.0 | Swagger UI |
| 工具 | Lombok | |

> 关于「Java Spring 3」：Spring Boot 3 在 2026 年已经停止开源支持，直接上 4.1.2 可以少一次大版本迁移。
> 如果你所在团队必须用 3.x，把 `pom.xml` 里的 parent 版本换成 3.5.x，并把 `mybatis-plus-spring-boot4-starter` 换成 `mybatis-plus-spring-boot3-starter` 即可，代码本身不用改。

## 接口契约（改接口必看）

**[`docs/api-contract.md`](docs/api-contract.md)** 是前后端之间的唯一约定来源，包含 135 个接口的名称、方法、路径、权限、入参、出参、错误码与示例，以及枚举字典和变更记录。

维护规则：**任何改动对外契约的提交，必须同时更新该文件的「接口总览表 + 接口详情 + 变更记录」**。判断标准、版本号规则见文档开头「§0 维护规则」。

> Swagger（`/swagger-ui.html`）由代码自动生成，能看字段但看不到权限与业务规则；契约文档是手工维护的权威版本，两者不一致时以文档为准并修正代码。

## 目录结构

```
server/
├── mvnw / mvnw.cmd              # Maven Wrapper，本机无需装 Maven
├── pom.xml
├── config/application-dev.yml   # 本地覆盖配置（数据库密码），不进 git
├── db/schema.sql                # 建库脚本（含 figure_product、warehouse、shelf、inbound_order、inbound_item、transfer_order、transfer_item、stock、manufacturer、supplier、acg_work、sys_message、work_todo、attendance_record、leave_apply、overtime_apply 等业务表）
├── docs/api-contract.md         # 接口契约（对外唯一约定，改接口必须同步）
└── src/main/
    ├── java/com/figureerp/
    │   ├── FigureErpServerApplication.java
    │   ├── common/              # 公共能力，不含业务
    │   │   ├── result/          # Result / ResultCode / PageResult 统一响应
    │   │   ├── exception/       # BusinessException + 全局异常处理
    │   │   └── entity/          # BaseEntity（主键/审计字段/逻辑删除）
    │   ├── config/              # MyBatis-Plus、跨域、接口文档、字段自动填充
    │   └── module/              # 业务模块，一个模块一个包
    │       └── system/          # 系统模块（健康检查示例）
    │           └── controller/
    └── resources/
        ├── application.yml      # 公共配置
        ├── application-dev.yml  # 开发环境
        ├── application-prod.yml # 生产环境
        └── mapper/              # MyBatis XML，按模块建子目录
```

### 新增一个业务模块的约定

以「手办档案」为例，在 `module/` 下建包：

```
module/stock/
├── controller/FigureController.java     # 只做参数接收与响应封装
├── service/FigureService.java            # 接口
├── service/impl/FigureServiceImpl.java   # 实现，继承 ServiceImpl<Mapper, Entity>
├── mapper/FigureMapper.java              # 继承 BaseMapper<Figure>
├── entity/Figure.java                    # 继承 BaseEntity
├── dto/FigureQuery.java                  # 入参
└── vo/FigureVO.java                      # 出参
```

## 本地运行

```bash
cd server

# 1. 建库（只需执行一次）
mysql -uroot -p < db/schema.sql

# 2. 填本机数据库密码
#    编辑 config/application-dev.yml（该目录已被 .gitignore 忽略，密码不会进仓库）
#    —— 也可以不改文件，改用环境变量：export DB_PASSWORD=你的密码

# 3. 启动
./mvnw spring-boot:run
```

- 服务地址：http://localhost:8080
- 健康检查：http://localhost:8080/api/system/health
- 数据库连通检查：http://localhost:8080/api/system/db
- 接口文档：http://localhost:8080/swagger-ui.html

> **关于配置分层**：`src/main/resources/application-dev.yml` 里密码写的是 `${DB_PASSWORD:}`（空默认值），
> 实际密码放在 `server/config/application-dev.yml`。Spring Boot 会优先加载 `file:./config/`
> 下的配置，所以这个文件能覆盖 classpath 里的同名配置，同时又不进 git。
> 注意该路径是相对**工作目录**的，启动时要在 `server/` 目录下执行。

> 开发环境把 `hikari.initialization-fail-timeout` 设成了 `-1`，所以**数据库没连上也能先启动**，
> 方便只调前端或看接口文档；真正查库时才会报连接错误。数据库是否连上，直接看 `/api/system/db` 的返回。

## 响应与异常约定

所有接口统一返回：

```json
{ "code": 200, "message": "操作成功", "data": {} }
```

- 成功：`code = 200`
- 失败：`code != 200`，`message` 可直接展示给用户
- **异常一律以 HTTP 200 返回**，前端只需判断 `code`，不用再区分 HTTP 状态码
- 分页数据用 `PageResult`：`{ records, total, page, size, pages }`

业务失败直接抛 `BusinessException`，由 `GlobalExceptionHandler` 统一转换，Controller 不需要 try-catch。

## 已配置 / 待补

- [x] 统一响应、全局异常、参数校验
- [x] MyBatis-Plus 分页插件、审计字段自动填充、逻辑删除
- [x] 跨域（允许 5173）
- [x] Swagger 接口文档
- [x] MySQL 连接打通（`/api/system/db` 可自检）
- [x] 前端请求封装对接（axios 拦截器 + 统一错误提示）
- [x] 员工表 + 登录鉴权（JWT + BCrypt）
- [x] 员工管理 CRUD + 权限修改（角色/状态），带管理员保护规则
- [x] 业务表结构与模块 CRUD（已落地：figure_product 手办商品模块、warehouse 仓库 / shelf 货架 / stock 库存模块、inbound_order 出入库与 transfer_order 转储、manufacturer 厂商目录、supplier 供应商目录、acg_work ACG 作品与热度分析模块、sys_message 个人消息中心、work_todo 个人待办）
- [ ] 大客户目录模块（前端仍是占位页）
- [ ] 操作日志切面
- [ ] 更多业务模块（订单等）

## 认证与用户

### 接口

| 方法 | 路径 | 说明 | 是否需要登录 |
|---|---|---|---|
| POST | `/api/auth/login` | 账号密码登录，返回 JWT | 否 |
| GET | `/api/auth/me` | 当前登录用户信息 | 是 |
| POST | `/api/auth/logout` | 退出（无状态，前端删令牌即可） | 是 |
| GET | `/api/system/users` | 分页查询员工（管理员/主管） | 是 |
| GET | `/api/system/users/{id}` | 员工详情 | 是 |
| POST | `/api/system/users` | 新增员工 | 是，管理员 |
| PUT | `/api/system/users/{id}` | 编辑员工（角色/状态/介绍/备注） | 是，管理员 |
| DELETE | `/api/system/users/{id}` | 删除员工（逻辑删除） | 是，管理员 |
| PUT | `/api/system/users/{id}/password` | 重置密码 | 是，管理员 |
| PUT | `/api/system/users/{id}/status` | 启用 / 停用 | 是，管理员 |
| GET | `/api/system/dicts` | 字典：角色 / 状态 | 是 |

### 令牌怎么用

登录成功后拿到 `data.token`，后续请求加请求头：

```
Authorization: Bearer eyJhbGciOiJIUzM4NCJ9...
```

`AuthInterceptor` 会解析令牌并把用户放进 `UserContext`，业务代码里直接
`UserContext.requireId()` 就能拿到当前用户 id，不用一层层传参。

白名单：`/api/auth/login`、`/api/system/health`、`/api/system/db` 不需要登录。
其余 `/api/**` 全部拦截，未登录返回 `{ "code": 401, "message": "请先登录" }`（仍是 HTTP 200 约定）。

### 权限模型（员工权限管理）

「使用权限」由两个维度组成：

| 维度 | 值 | 决定什么 |
|---|---|---|
| `role` 角色 | 12 个角色，分管理级 / 主管级 / 执行级三层（见下表） | 能**操作**什么功能、能查看哪些数据 |
| `status` 状态 | 1 启用 / 0 停用 | 账号能否登录 |

角色定义在 `common/constant/UserRole`，每个角色带 `group`（板块，前端下拉分组）和 `level`（权限层级）：

| 层级 | level | 角色 | 能做什么 |
|---|:--:|---|---|
| 管理级 | 3 | ADMIN 管理员、GM 总经理 | 员工账号增删改 + 全部业务 |
| 主管级 | 2 | 财务 / 销售 / 物流 / 人事 各主管（旧版 `MANAGER` 同层） | 维护业务数据：商品、仓库、货架、ACG、发消息（**物流价格是例外，按角色编码判断，见物流章节**） |
| 执行级 | 1 | 对应的各专员（旧版 `STAFF` 同层） | 只读业务数据 |

权限校验只认层级：`CurrentUserService.requireManager()` 要求 `level >= 2`，
`requireAdmin()` / 员工账号维护要求 `level >= 3`。新增角色时在枚举里加一行并指定层级即可，
不用改表、不用改权限代码。前端也不重复写角色清单 —— 登录信息里的 `roleLevel` 直接决定按钮是否可点。

权限校验在 `UserService` 里做（不是 Controller）：每次操作都从库里重新读当前用户的角色，
所以**被降级的账号立刻失去管理权限**，不用等令牌过期。

**请假 / 加班：按申请人层级流转的审批链**（v2.13 起，两条线口径统一）。

| 申请人 | 审批人 | 说明 |
|---|---|---|
| 各部门专员（`*_STAFF` / `STAFF`） | **本部门主管** | 主管通过即完成，不再上送 |
| 各部门主管（`*_MANAGER` / `MANAGER`） | **总经理** | 主管自己的单不走自己 |
| 总经理 `GM` | **管理员** | 由另一名管理级复核 |
| 管理员 `ADMIN` | 另一名管理级 | 系统内没有其他管理级时，提交即自动通过 |

- 管理员是**超级审批人**，可以审批任意部门、任意层级的单；
- 任何角色都**不能审批自己提交的单**；
- 「本部门」由角色映射推导：`SALES_STAFF → SALES_MANAGER`、`FINANCE_STAFF → FINANCE_MANAGER`、
  `LOGISTICS_STAFF → LOGISTICS_MANAGER`、`HR_STAFF → HR_MANAGER`、`STAFF → MANAGER`；
  系统暂无部门字段，同部门有多名主管时任意一名都可审批。
- **数据范围**：管理级与人事岗看全部；主管看「自己 + 本部门下属」；其他角色只看自己。
  列表 / 详情 / 统计共用同一套范围判断（`scope` 与 `canView`），不会出现
  「列表看不到但统计算进去」或「列表能看、点进去 403」。
- 下属按单据里的 `role` 快照匹配 —— 员工调岗后历史单仍留在原主管名下。
- **加班单只能本人提交**（v2.14 起）：主管、人事、管理级都不能代他人提，也不代他人编辑 / 删除，
  对下属的单只有审批权；`OvertimeSaveRequest.userId` 传他人 ID 返回 `403`。
  请假单仍保留管理级代提（`LeaveService#resolveTarget`）。

**角色必填**：`sys_user.role` 为 `NOT NULL` 且**没有默认值**，员工录入时下拉必须选一个；
后端按枚举校验，空值返回 `1003 请选择角色`，非法值返回 `1003 角色不合法`。

内置保护规则：

- 不能删除自己 / 停用自己 / 修改自己的角色
- 系统至少保留一个启用状态的管理级账号（管理员或总经理），最后一个不能被删/停/降级
- 登录账号创建后不可修改（密码走单独的重置接口）
- 密码 BCrypt 加密，重置密码不需要旧密码

### 员工隐私信息与变更单

员工维护的「隐私信息」有 5 个字段：`gender` / `birth_date` / `id_card` / `native_place` / `household_address`，
全部可空。可见性按角色分三档：

| 角色 | 隐私栏 | 身份证号 | 直接编辑 |
|---|---|---|---|
| 管理员 / 总经理 | 可见 | **明文** | 可以 |
| 人事主管 | 可见 | **掩码**（前 6 后 4，如 `110105********002X`） | 可以 |
| 人事专员 | 可见 | 掩码 | 不可以，须提交变更单 |
| 其他角色 | 不下发（字段为 null） | 不下发 | 不可以 |

性别、出生日期、户籍地址对能看的人一律明文，**不掩码**；只有身份证号按上表处理。
掩码只发生在出参（`UserConverter.toPrivacyVO` → `PrivacyUtil.maskIdCard`），数据库里始终存明文。

人事专员改员工走审批流（`UPC-01` ~ `UPC-06`）：

```
专员提交（UPC-04）→ 员工档案不变，生成 P 待审批单
                  → 人事主管审批（UPC-05）：A 通过才把 afterData 整份写回 / R 驳回不动档案
                  → 申请人可撤销待审单（UPC-06）
```

- 变更单头 `sys_user_change` 存 `beforeData` / `afterData` 两份 JSON 快照（整份可编辑字段），
  审批时先比对当前档案与 `beforeData`，提交后被别人改过就拒绝审批，避免覆盖新数据。
- 同一员工同时只允许一张 `P` 单；驳回 / 撤销都是终态，员工档案完全不动。
- 看不到原身份证号的人事岗，表单里显示的是掩码串 —— 填 `idCardNew` 才覆盖号码，
  留空保持原号；掩码串绝不会写进数据库。管理级仍用 `idCard` 直接传明文。
- 专员可申请修改**整个编辑表单**（姓名 / 角色 / 状态 / 介绍 / 备注 / 隐私栏），
  账号与密码不在范围内；改自己角色、停用自己、降级最后一个管理员这类高危改动在提交和审批时各校验一次。

### 用户表 `sys_user`

| 字段 | 说明 |
|---|---|
| `username` | 登录账号，唯一，创建后不可改 |
| `real_name` | 员工姓名（右上角显示的就是它） |
| `password` | BCrypt 哈希，**不存明文**，任何接口都不返回 |
| `role` | 角色编码（必填，无默认值）：ADMIN / GM / FINANCE_MANAGER / … / HR_STAFF，旧版 MANAGER / STAFF 兼容保留，见上方角色表 |
| `gender` | 性别：MALE / FEMALE / UNKNOWN，明文，可空 |
| `birth_date` | 出生日期，明文，可空 |
| `id_card` | 身份证号，**明文入库**，出参按权限掩码，可空 |
| `native_place` | 籍贯，明文，可空 |
| `household_address` | 户籍地址，明文，可空 |
| `intro` | 员工介绍 |
| `remark` | 备注 |
| `status` | 1 启用 / 0 停用（停用后不能登录） |
| `last_login_time` | 最后登录时间，每次登录更新 |

### 初始账号

首次启动时，如果 `sys_user` 表为空，会自动创建：

```
账号：admin
密码：admin123
姓名：系统管理员
```

由 `config/DataInitializer` 完成，受 `app.init-admin.enabled` 控制；
上线前请把 `enabled` 改成 `false`，或用 `ADMIN_INIT_PASSWORD` 环境变量指定强密码。

### 配置项

```yaml
app:
  jwt:
    secret: ${JWT_SECRET:...}   # HS256 密钥，至少 32 字节，生产必须用环境变量覆盖
    expire-seconds: 28800       # 8 小时
  init-admin:
    enabled: true
```

> **踩坑记录**：Spring Boot 4 默认用 **Jackson 3**（`tools.jackson.*`），
> 不再自动提供 `com.fasterxml.jackson.databind.ObjectMapper` 这个 Bean。
> 拦截器里写 JSON 响应要用 `tools.jackson.databind.ObjectMapper`。
> 另外 `jjwt-jackson` 自带的是 Jackson 2，两者可以共存，不冲突。

## 物流管理模块（module/logistics）

### 数据模型 `logistics_price`

一条记录 = 某供应商从某出发地到某目的地的一档价格，计价用国内快递通用的「首重 + 续重」：

```
重量 ≤ 首重        → 总价 = 首重价
重量 > 首重        → 总价 = 首重价 + ceil((重量-首重)/续重单位) × 续重单价
```

- 目的地按「省」配置，`dest_city` 留空表示全省统一价；给某城市单独设价后，查询该城市时**城市级优先**，
  查其他城市自动回落到省级价（适合新疆、西藏等需要按城市细调的场景）
- 表为空时 `LogisticsDataInitializer` 会生成 **8 家供应商 × 34 个省级行政区** 的参考价
  （顺丰/京东/中通/圆通/韵达/申通/极兔/EMS），由 `app.init-logistics.*` 控制，只填空表、重启无副作用

### 价格改动走审批流（本模块的重点）

**没有「直接改价」的接口。** 五个写动作（新增 / 改价 / 删价 / 启停 / 批量设置全国价）统一提交成一张
**变更单**，审批通过才真正写进 `logistics_price`。原来那 5 个直改接口（`LOG-03`~`LOG-07`）已经删掉 ——
只要还留着一个口子，审批就是摆设。

**支持哪五个动作，看的是「整张单在做什么」和「这一条明细在做什么」两个维度：**

| 维度 | 取值 | 落在哪 |
|---|---|---|
| `changeType`（整张单） | `S` 单条新增 / `U` 单条修改 / `D` 单条删除 / `T` 启停 / `B` 批量设置全国价 | `logistics_price_change.change_type` |
| `action`（单条明细） | `CREATE` / `UPDATE` / `DELETE` / `STATUS` | `logistics_price_change_item.action` |

批量设置全国价的一批 34 条明细里，已存在省份走 `UPDATE`、第一次录入的走 `CREATE`，通过时分别 insert 和 update。

**审批流向**（提交时按申请人层级算好、落在单头 `required_level`，不在审批时按当前角色重算 ——
否则一旦人事变动，一张老单的审批口径就漂移了）：

| 申请人 | `required_level` | 谁能审 |
|---|:--:|---|
| 物流专员（level 1） | 2 | 物流主管、管理级 |
| 物流主管（level 2） | 3 | 管理级 |
| 管理员 / 总经理（level 3） | 3 | **另一名**管理级（admin ↔ GM 互相复核） |

**任何情况下都不可自审**：`canApprove` 里第一个判断就是 `applyUserId == me.id → false`。

**提交即下线**：`submit` 成功后，涉及到的旧价格 `status` 立刻置 `0`，报价接口（只查 `status = 1`）
当场报不出这一档，直到审批通过写入新价、或驳回 / 撤销按 `before_status` 还原。
这是业务方明确要的口径 —— 宁可短暂报不出价，也不能拿一个「正在改」的旧价去发货。

**其他几条保护：**

- 同一条价格同时只能有一张待审单；`CREATE` 也不能和另一张待审单里的同路线新增撞车 ——
  否则 A 提 12→15、B 提 12→18，两张都通过时后者覆盖前者，A 的审批人以为自己批的是最终价
- 提交前 `ensureApproverExists` 预检「系统里有没有够层级的审批人」，没有就直接报错。
  不预检会出现：单子提交成功、旧价已经下线，但系统里根本没有第二个够层级的人，这条运费永远报不出来
- 一张单只能针对同一供应商 + 同一出发地；跨供应商请分开提交（摘要概括不出来，审批人也难判断）
- 单号 `LPC + yyyyMMdd + 4 位`；变更单是审计流水，**不提供删除接口**，驳回与撤销靠 `R` / `C` 状态位表达

### 数据模型 `logistics_price_change` / `logistics_price_change_item`

单头存「谁在什么时候提交了什么、需要谁审、审成了什么」；明细存**改前 / 改后两套值**：

| 分组 | 字段 | 用途 |
|---|---|---|
| 改后 | `first_weight` / `first_price` / `additional_weight` / `additional_price` / `estimated_days` / `status` / `remark` / `dest_province` / `dest_city` | 审批通过时按这些值落库 |
| 改前 | `before_*` 同名字段 + `before_status` + `before_dest_province` / `before_dest_city` | 驳回 / 撤销时按 `before_status` 还原；详情里做改前改后对照 |

改前那套不能省：`submit` 就把旧价停用了，驳回时没有 `before_status` 就不知道原来该是启用还是停用。
`before_dest_province` / `before_dest_city` 是为了识别「只改了目的地」这种变更 —— 不比目的地的话，
把一条上海→广东的价改成上海→广西会被判成「未做任何修改」。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/logistics/prices` | 分页查询（供应商/出发地/目的地/状态/关键字），带 `pendingChangeNo` 标出「变更待审」 | 登录 |
| GET | `/api/logistics/prices/{id}` | 详情 | 登录 |
| GET | `/api/logistics/quote` | 运费报价：给定出发地+目的地+重量，返回各家对比（按总价升序，**只算启用价**） | 登录 |
| GET | `/api/logistics/dicts` | 字典：供应商/省份（含城市与运费区域）/已配置出发地 | 登录 |
| GET | `/api/logistics/price-changes/page` | 变更单分页（状态/类型/供应商/关键字，`onlyMine` / `onlyPendingForMe`） | 物流岗 + 管理级 |
| GET | `/api/logistics/price-changes/summary` | 统计卡：总数 / 待审批总数 / 等我审批 / 本月通过 / 本月驳回 | 物流岗 + 管理级 |
| GET | `/api/logistics/price-changes/dicts` | 变更类型 / 单据状态 / 明细动作字典 | 物流岗 + 管理级 |
| GET | `/api/logistics/price-changes/{id}` | 变更单详情（含改前改后与差异行） | 物流岗 + 管理级 |
| POST | `/api/logistics/price-changes` | **提交变更**（五个写动作共用，靠 `changeType` + `action` 区分） | 物流岗 + 管理级 |
| PUT | `/api/logistics/price-changes/{id}/approve` | 审批：`A` 通过 / `R` 驳回（驳回必须填原因） | 物流岗 + 管理级，且非申请人 |
| PUT | `/api/logistics/price-changes/{id}/cancel` | 撤销（仅申请人本人、仅待审批） | 申请人本人 |

### 权限：按角色编码，不按层级

价格维护这块是 `UserRole.canManage`（主管级及以上）的**例外**：只对
`LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM` 四个角色编码开放。

- 物流专员虽然只是执行级（level 1），但价格变更正是他发起的，用 `level >= 2` 会把他挡在门外；
- 反过来，其他部门的 level 2 主管也不该看到物流的价目表 —— 所以这里不能按层级判断。

同一份角色清单在四处使用：`LogisticsPriceChangeService#requireMaintainer`（后端）、
`canMaintainLogisticsPrice()`（前端工具）、`menuConfig` 的 `roles`（菜单）、路由 `meta.roles` + 守卫（拦截直连）。
菜单藏起来只是「看不见」，守卫保证「进不去」—— 两者都要。

> 查询侧（`/prices`、`/quote`、`/dicts`）仍对**全部登录用户**开放：价格是销售报价、客服核对的日常入口。
> 真正需要收紧的是「维护」入口与变更单接口，不是查询。

### 运费区域

`FreightZone` 把全国划成 10 个区域（华东/华北/华中/华南/东北/西南/西北/新疆/西藏/港澳台），
每个区域有「首重加价 + 续重加价 + 时效增加」三个偏移量，叠加在供应商的华东基准价上生成初始价。
供应商基准价在 `LogisticsSupplier` 枚举里，**只影响首次初始化**，之后以数据库为准。

### 扩展新出发地

未来开新仓（比如从广州发货）不需要改代码：

1. 在「物流价格维护 → 批量设置全国价」里把出发地切到新城市，填一遍价格后**提交变更单**，
   等物流主管（或管理级）审批通过才真正落库；
2. 查询页的出发地下拉会自动出现新出发地（数据来自 `/api/logistics/dicts` 的 `origins`）。

### 物流单 `logistics_order` / 明细 `logistics_order_item`

菜单：**物流管理 → 物流单列表**。一张单 = 一次发货，记录「包裹在路上」的事实。

**为什么不复用出入库单**：出入库单管的是「库存增减」，物流单管的是「包裹到哪了」。
一张出库单可能拆成多个包裹，一个包裹也可能合并多张出库单的货，两者是多对多关系；
硬塞进 `inbound_order` 就得并排放两套语义不同的字段，库存和运输两种事实会互相打架。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `order_no` | varchar(30) | 单号 `LO + yyyyMMdd + 4 位`，未删除记录内唯一 |
| `supplier_code` | varchar(20) | 物流供应商编码，见 `LogisticsSupplier`，可空 |
| `waybill_no` | varchar(50) | 快递运单号，手填，可空（下单时可能还没出号） |
| `status` | char(1) | `C` 已创建 / `T` 运输中 / `A` 已到达 / `X` 已取消 |
| `origin_province` / `origin_city` / `origin_district` | varchar(30) | 发货地，省留空按上海市 |
| `dest_province` / `dest_city` / `dest_district` | varchar(30) | 收货地，省必填 |
| `dest_address` | varchar(255) | 详细收货地址 |
| `receiver_name` / `receiver_phone` | varchar(50) / varchar(30) | 收件人 |
| `total_quantity` | int | 件数合计，按明细重算 |
| `total_weight` | int | 重量合计（g）= Σ 件数 × 商品带盒重量，按明细重算 |
| `freight_amount` | decimal(10,2) | 运费（元），可空 |
| `ship_time` / `arrive_time` | datetime | 发货时间（C→T）/ 到达时间（T→A） |
| `operator` | varchar(50) | 经办人，默认当前登录用户 |
| `remark` | varchar(500) | 备注，状态流转会追加 `[时间 操作人] 动作：备注` 留痕 |

明细表 `logistics_order_item`：`logistics_id` + `product_id` + `quantity`，
`product_name` / `product_code` / `unit_weight` 是**下单时快照** —— 商品后来改名或删除，历史单仍显示发货时的信息。

**状态机（单向，不可回退）**

```
C 已创建 ──发货──▶ T 运输中 ──到达──▶ A 已到达（终态）
    │                  │
    └────── 取消 ──────┴──▶ X 已取消（终态）
```

- 判定集中在 `LogisticsOrderStatus.canTransit`，接口与出参按钮开关（`canEdit` / `canCancel` / `canDelete` / `nextStatus`）同源。
- 发货写 `shipTime`、到达写 `arriveTime`，都由后端取时间，不接受前端传值。
- 不支持回退：包裹发出后把状态改回「已创建」只会让列表和实际运输对不上，要纠正就取消重开一张单。
- **编辑 / 删除只对 `C 已创建` 开放**；运输中要止损请用「取消」，已到达为终态。

**权限**：查询对所有登录用户开放（客服、销售都要查件）；写操作（新增/编辑/状态/删除）只给
`LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM` 四个角色编码 —— 按角色不按层级，
物流专员是执行级，但录单发货正是他的日常操作（`LogisticsOrderService#requireOperator`）。

**演示数据**：`LogisticsOrderDataInitializer` 在表为空时写 4 条演示单（四种状态各一条），
商品取自商品档案前 4 个启用商品；表非空即跳过，页面上的增删改重启不会还原。
开关：`app.init-logistics-order.enabled`。

### 物流单接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/logistics/orders/page` | 分页查询（单号/运单号/收件人/电话/商品名模糊 + 状态/供应商/日期区间） | 登录 |
| GET | `/api/logistics/orders/{id}` | 详情（含明细） | 登录 |
| GET | `/api/logistics/orders/summary` | 统计卡（各状态单数 + 本月新增/到达） | 登录 |
| GET | `/api/logistics/orders/dicts` | 字典（供应商/状态/省市/发货地） | 登录 |
| POST | `/api/logistics/orders` | 新增（件数重量按明细重算） | 物流岗 + 管理级 |
| PUT | `/api/logistics/orders/{id}` | 编辑（明细整体替换，仅已创建） | 物流岗 + 管理级 |
| PUT | `/api/logistics/orders/{id}/status` | 状态流转（发货 / 到达 / 取消） | 物流岗 + 管理级 |
| DELETE | `/api/logistics/orders/{id}` | 删除（仅已创建） | 物流岗 + 管理级 |

详细入参 / 出参 / 错误码见契约文档 §7.2 与 §13.27。

## 商品（手办）管理模块（module/product）

手办商品的档案维护与列表查询：录入图片、长宽高、带盒重量，支持多条件查询。对应前台「商品维护 → 商品列表」。

### 数据模型 `figure_product`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `name` | varchar | 商品名称（手办全称），非空 |
| `code` | varchar | 货号 / SKU，可空，唯一 |
| `manufacturer_id` | bigint | 厂商 `manufacturer.id`，商品的**品牌来源**（下拉选择），可空 |
| `brand` / `series` / `character_name` / `material` | varchar | 品牌名称快照 / 系列 / 角色名 / 材质，可空 |
| `work_id` | bigint | ACG 作品 `acg_work.id`，商品的**作品来源**（下拉选择，见下节），可空，带 `idx_work_id` |
| `length_cm` / `width_cm` / `height_cm` | decimal(6,1) | 长 / 宽 / 高（cm），可空 |
| `weight_with_box` | int | **带盒重量（g，克）**，含外包装盒，非空、> 0 |
| `images` | text | 商品图片 URL，逗号分隔，3~4 张 |
| `remark` | varchar | 备注 |
| `status` | tinyint | 1 启用 / 0 停用 |
| 审计字段 + `deleted` | — | 来自 `BaseEntity`（逻辑删除） |

表为空时 `ProductDataInitializer` 会插入 6 条演示数据（初音未来/明日香/御坂美琴/蕾姆/帕瓦/樱花版初音），受 `app.init-product.enabled` 控制（默认开启，只填空表）。

### 品牌来自厂商目录

- `brand` 不再是自由文本的「事实来源」：商品的品牌通过 `manufacturer_id` 关联「目录维护 → 厂商目录维护」，前端是下拉选择（`GET /api/manufacturer/options`）。
- 保存时若传了 `manufacturerId`，后端用厂商的**当前名称**写入 `brand` 快照；未传则保留请求里的自由文本，兼容历史数据。
- 查询 / 详情时按 `manufacturerId` 反查厂商，用厂商最新名称覆盖 `brand`（`brand` 与 `manufacturerLogo` 一并返回），因此**厂商改名后商品列表自动跟随**；厂商停用不影响展示，逻辑删除才退回快照文本。
- 列表筛选用 `manufacturerId` 精确匹配（下拉），`brand` 模糊查询保留给未关联厂商的老数据。
- ⚠️ `manufacturer_id` / `brand` 使用了 `FieldStrategy.ALWAYS`（为了让「编辑时清空」能写成 NULL），因此**任何局部更新都必须走 `LambdaUpdateWrapper`**，不能拿空实体 `updateById`，否则会把这两列写成 NULL（`updateStatus` 已按此实现）。

### 作品来自作品目录

- 商品的「作品来自」通过 `work_id` 关联「目录维护 → 作品目录及维护」，前端是**可搜索的下拉**（`GET /api/acg/options`，只返回启用作品，按热度取前 200 条，支持按作品名 / 原名远程过滤）。
- 与品牌不同，**作品名不落快照列**：列表 / 详情都按 `work_id` 回查 `acg_work` 取当前名称（出参 `workName` + `workTypeText`），所以**作品改名后商品自动跟随**。作品被逻辑删除时 `workName` 为空，`workId` 仍保留原值，方便排查「这件商品原本挂在哪部作品上」。
- 保存时若 `workId` 查不到对应作品，抛 `1001 所选作品不存在或已被删除`，不会写入脏数据；停用的作品仍允许保存（老数据要能编辑）。
- 字段可空：老商品没有关联作品，强制必填会让这批商品编辑不了。
- ⚠️ `work_id` 同样是 `FieldStrategy.ALWAYS`，编辑传 `null` 才会真正清空 —— 局部更新同样要走 `LambdaUpdateWrapper`。

### 图片上传与存储

- 上传接口 `POST /api/product/upload`（multipart，登录即可，任意角色），由 `FileStorageService` 校验 content-type 与扩展名白名单、单张大小（默认 5MB）后落盘到 `{user.dir}/uploads/products/`。
- 返回相对 URL `/uploads/products/<uuid>.<ext>`，通过 `WebMvcConfig` 注册的静态资源处理器对外提供（无需鉴权，可直接访问）。
- 前端 `el-upload` 改用 `:http-request` 自定义上传（axios 带 `Authorization`），规避浏览器端 `action` 不携带令牌的问题；保存时只提交服务端返回的真实 URL（不要传 `blob:` 临时地址）。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/product/page` | 分页查询（名称/货号/厂商/系列/角色名 + 状态） | 登录 |
| GET | `/api/product/{id}` | 详情 | 登录 |
| POST | `/api/product` | 新增（带盒重量>0、图片 3~4 张、货号唯一） | 管理员/主管 |
| PUT | `/api/product/{id}` | 编辑 | 管理员/主管 |
| DELETE | `/api/product/{id}` | 删除（逻辑删除） | 管理员/主管 |
| PUT | `/api/product/{id}/status` | 启用/停用 | 管理员/主管 |
| POST | `/api/product/upload` | 上传单张图片，返回 URL | 登录 |

详细入参 / 出参 / 错误码见契约文档 §8 与 §3.6。

## 库存基础档案模块（module/stock：仓库 / 货架 / 出入库 / 转储 / 库存）

库存管理下的五个页面：仓库设置（库位管理 / 货架管理）、出入库记录、转储、手办库存列表。原先的数据都写死在页面里（`LocationManage/index.vue`、`ShelvesManage.vue`），现已全部落库，查询 / 新增 / 编辑 / 删除 / 详情都走接口，操作后立即重新拉取列表。

层级关系：`仓库 → 货架 → 库位`。仓库是顶层，货架挂在仓库下且必选仓库。

> 原「区域配置」页面（`area` 表 / AREA-* 接口）已下线，层级由 `仓库 → 区域 → 货架` 简化为 `仓库 → 货架`；货架、入库单、库存都不再有 `area_id`。老库里的 `area` 表与 `area_id` 列没有物理删除，但代码已不读写，确认不再回滚后可按需 `DROP`。

### 仓库档案 `warehouse`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `warehouse_code` | varchar(50) | 仓库代码，非空；未删除记录中唯一 |
| `warehouse_name` | varchar(100) | 仓库名称，非空 |
| `warehouse_address` | varchar(255) | 仓库地址，可空 |
| `is_return` | char(1) | `N` 正常仓 / `Y` 退货仓 |
| `status` | char(1) | `A` 使用中 / `C` 盘库中 / `D` 停用中 |
| `remark` | varchar(500) | 备注 |
| `sort_no` | int | 排序号，越小越靠前 |
| 审计字段 + `deleted` | — | 来自 `BaseEntity`（逻辑删除） |

表为空时 `WarehouseDataInitializer` 会插入 12 条初始仓库（上海 / 北京 / 广州 / 成都 / 杭州 / 深圳，含退货仓），受 `app.init-warehouse.enabled` 控制（默认开启，只填空表）。

> `warehouse_code` 没有建 UNIQUE 索引：本表用逻辑删除，若建唯一索引，删掉的记录会一直占用代码，导致改错后无法重建同代码仓库。唯一性由 Service 层在「未删除记录」范围内校验。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/warehouse/page` | 分页查询（代码/名称模糊，类型/状态过滤） | 登录 |
| GET | `/api/warehouse/{id}` | 详情 | 登录 |
| POST | `/api/warehouse` | 新增（代码在未删除记录中唯一） | 管理员/主管 |
| PUT | `/api/warehouse/{id}` | 编辑 | 管理员/主管 |
| DELETE | `/api/warehouse/{id}` | 删除（逻辑删除，代码可复用） | 管理员/主管 |
| PUT | `/api/warehouse/{id}/status` | 修改状态（A/C/D） | 管理员/主管 |

详细入参 / 出参 / 错误码见契约文档 §9。

### 出入库单 `inbound_order` / 明细 `inbound_item`

库存管理 → 出入库记录 页面维护的数据。一条 `inbound_order` = 一次出入库业务（一张单据），
手办明细放在 `inbound_item`，一张单可以有多款手办，**也可以跨多个货架**（每行明细带自己的 `shelf_id`）。

**一张表两个方向**，靠 `direction` 区分，而不是拆成两张表：

| 方向 | 流程 | 状态集 | 单号前缀 |
|---|---|---|---|
| `IN` 入库 | 先落草稿 `D`，确认后才累加库存 | `D` 待入库 / `C` 已入库 / `X` 已作废 | `RK` |
| `OUT` 出库 | **保存即扣库存**、直接落 `C`，没有草稿态 | `C` 已出库 / `X` 已作废 | `CK` |

拆两张表的代价是列表要 UNION、统计要写两遍、转储台账还得往两处写；共用一张表只要多一个 `direction` 列，
「出入库记录」页天然就是一屏看全。

`inbound_order`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `inbound_no` | varchar(50) | 单号，如入库 `RK202611070001` / 出库 `CK202611100001`；**未删除**范围内唯一 |
| `direction` | char(3) | `IN` 入库 / `OUT` 出库；默认 `IN` |
| `inbound_type` | char(1) | 入库 `P` 采购 / `R` 退货 / `T` 调拨 / `O` 其他；出库 `S` 销售 / `D` 报损 / `U` 领用 / `A` 盘点盘亏 |
| `warehouse_id` | bigint | 仓库 `warehouse.id`，必填 |
| `shelf_id` | bigint | 货架 `shelf.id`，可空；须与仓库一致。**只是「整单同货架」的快照**：明细各行货架一致时服务层写这个值，一张单跨多个货架时写 `NULL`，真实库位在 `inbound_item.shelf_id` 上 |
| `supplier_id` | bigint | 供应商目录 `supplier.id`，可空；**出库方向恒为 `NULL`** |
| `supplier` | varchar(100) | 供应商名称**快照**（目录改名 / 删除后历史单不变），可空；**出库方向恒为 `NULL`** |
| `status` | char(1) | 入库 `D` 待入库 / `C` 已入库；出库 `C` 已出库；两者都能 `X` 已作废 |
| `transfer_id` | bigint | 来源转储单 `transfer_order.id`；非空说明这行由转储自动生成，只读 |
| `total_quantity` | int | 明细数量合计，**服务层按明细重算** |
| `total_amount` | decimal(12,2) | 明细金额合计，**服务层按明细重算** |
| `inbound_time` | datetime | 入库时间，留空取当前时间 |
| `operator` | varchar(50) | 经办人，留空取当前登录用户姓名 |
| `remark` | varchar(500) | 备注 |
| 审计字段 + `deleted` | — | 来自 `BaseEntity`（逻辑删除） |

`inbound_item`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `inbound_id` | bigint | 所属入库单 `inbound_order.id` |
| `product_id` | bigint | 手办 `figure_product.id` |
| `product_name` / `product_code` | varchar | 下单时的**快照**，手办改名 / 下架后历史单仍显示当时信息 |
| `shelf_id` | bigint | **本行库存所在的货架**，可空（空 = 该仓库「未指定货架」那一层）；库存按 `(product_id, warehouse_id, shelf_id)` 定位，所以同款手办可以拆成两行放在不同货架 |
| `quantity` | int | 入库 / 出库数量，> 0 |
| `unit_price` | decimal(10,2) | 入库单价，可空；出库时由服务层按源库位均价回填 |
| `amount` | decimal(12,2) | 小计 = 数量 × 单价，服务层计算 |
| `remark` / `sort_no` | — | 明细备注、排序号 |

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/inbound/page` | 分页查询（单号/供应商/经办人/手办名称模糊，方向/仓库/类型/状态/日期区间过滤） | 登录 |
| GET | `/api/inbound/{id}` | 详情（含明细） | 登录 |
| GET | `/api/inbound/summary` | 统计卡（待入库数 + 本月入库单数/件数/金额 + 本月出库单数/件数/成本） | 登录 |
| GET | `/api/inbound/dicts` | 方向 / 入库类型 / 出库类型 / 状态字典 | 登录 |
| POST | `/api/inbound` | 新增（单号可留空自动生成；出库保存即扣库存） | 管理员/主管 |
| PUT | `/api/inbound/{id}` | 编辑（仅入库待入库；明细整体替换） | 管理员/主管 |
| DELETE | `/api/inbound/{id}` | 删除（仅入库待入库；主表 + 明细一起逻辑删除） | 管理员/主管 |
| PUT | `/api/inbound/{id}/confirm` | 确认入库（D → C，仅入库方向） | 管理员/主管 |
| PUT | `/api/inbound/{id}/cancel` | 作废（D/C → X；出库作废会把货加回） | 管理员/主管 |

详细入参 / 出参 / 错误码见契约文档 §9（INB-01~09）。

设计说明：

- **为什么拆主表 + 明细**：一次到货通常包含多款手办，塞进主表只能记成多条互不关联的记录，或者把商品名拼成一坨文本，无法统计单品入库量。
- **合计为什么后端算**：`totalQuantity` / `totalAmount` / `amount` 一律按明细重算，忽略前端传值，避免列表数字与明细对不上。
- **确认 / 作废为什么用 `LambdaUpdateWrapper`**：`supplier` / `shelf_id` / `remark` 标了 `FieldStrategy.ALWAYS`（编辑时要能清空），如果用空实体 `updateById`，这些列会被一并写成 `NULL`——所以只 `set` 状态列。
- **为什么货架在明细行上**：`stock` 的唯一键是 `(product_id, warehouse_id, shelf_id)` —— 同一款手办散在多层货架上是常态（波奇酱 2 件在 01-4、6 件在 01-3）。货架如果只挂在表头，一张单就只能动一个货架，这类货永远出不干净。所以 `shelf_id` 落在 `inbound_item`，`inbound_order.shelf_id` 退化为「整单同货架」的快照；明细判重键也随之从 `productId` 变成「`productId + shelfId`」，同款不同货架是合法的两行。`buildItems` 里行内 `shelfId` 优先、表头兜底，并对所有用到的货架做「存在 + 同仓库」批量校验。
- **库存联动**：库存增减**逐行定位**（`productId + warehouseId + 行 shelfId`，行上没填回退表头）。确认入库（`confirm`）在同一事务内调 `StockService.applyInbound` 累加 `stock`；已入库单作废调 `revertInbound` 按明细单价冲销回退，扣到 0 件自动删行。出库单保存时调 `applyOutbound` 扣减、作废时调 `revertOutbound` 按单据金额原样加回。
- **出库为什么一步生效**：出库是「货已经出库房了」的事实记录，再挂一个草稿态等于允许「先记一笔不扣库存的出库」，库存会和实物对不上。所以出库只提供「新建 / 作废」，不提供编辑 —— 填错就作废重开，作废会把货加回原库位。
- **出库成本怎么来**：出库单没有售价字段，明细的 `unit_price` / `amount` 由 `StockService.applyOutbound` 按源库位**加权均价**结转并回填。整行出完直接带走该行全部成本（避免除不尽留几分钱挂在空行上），出部分时按 `成本 × 出库数 / 在库数` 保留 2 位。作废按单据上记的金额加回，不按当时均价重算。
- **下架商品也能出库**：`buildItems` 查出商品档案已删时，出库方向退回库存快照取名称 / 货号（入库方向仍严格校验商品存在）。配合 `GET /api/stock/rows`（不传 `shelfId` 就返回该仓库**全部货架**的库存行），前端只能从**实际有货**的清单里挑，不至于把「货还在、档案没了」的库存永远锁死。
- **初始数据**：表为空时 `InboundDataInitializer` 写入 6 条演示单（4 入库 + 2 出库）+ 明细，受 `app.init-inbound.enabled` 控制；执行顺序 仓库(5) → 货架(20) → 手办(30) → 入库单(40)。出库种子必须晚于入库种子，否则库里没货可出。

### 库存 `stock`

库存管理 → 手办库存列表 页面展示的数据。一行 = **某一款手办在某个库位（仓库 / 货架）上的在库数量**，
页面按手办汇总（`SUM`），点「库位明细」看分布。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `product_id` | bigint | 手办 `figure_product.id`，必填 |
| `product_name` / `product_code` | varchar | 入库时的**快照**，商品下架后库存页仍要显示「这是什么货」 |
| `brand` | varchar(100) | 品牌快照 |
| `warehouse_id` | bigint | 所在仓库，必填 |
| `shelf_id` | bigint | 所在货架，可空（入库时没填就没有） |
| `quantity` | int | 在库件数，确认入库累加、作废回退 |
| `total_cost` | decimal(14,2) | 库存成本总额 = Σ 数量 × 单价；均价由 `总额 / 数量` 算出 |
| `last_inbound_time` | datetime | 最近一次入库时间 |
| 审计字段 + `deleted` | — | 来自 `BaseEntity`（逻辑删除） |

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/stock/page` | 分页（按手办聚合；名称/货号/品牌模糊、按仓库过滤、按件数/金额/入库时间/名称排序） | 登录 |
| GET | `/api/stock/summary` | 统计卡（在库款式 / 件数 / 金额 / 涉及仓库 / 占用库位） | 登录 |
| GET | `/api/stock/{productId}/locations` | 某款手办的库位明细 | 登录 |
| GET | `/api/stock/rows` | 某库位上有哪些手办（出库 / 转储选货用，带可用件数与均价） | 登录 |

详细入参 / 出参 / 错误码见契约文档 §9（STK-01~04）。

> `stock/page` 与 `stock/rows` 方向相反：前者「已知手办看它在哪些库位」，后者「已知库位看这里有哪些手办」。
> 出库 / 转储表单必须用后者 —— 先选库位再从**实际有货**的清单里挑，这样商品档案已下架但库存还在的款式也能清仓。

设计说明：

- **为什么没有写接口**：库存由单据驱动（入库确认累加、入库作废回退、出库保存扣减、转储两端增减），手工改库存会和出入库记录对不上账，所以这一层只读。
- **为什么存 `total_cost` 而不是均价**：均价是「总额 / 数量」的展示值。存均价的话，作废回退时除不干净——6 件 50 元 + 4 件 100 元入库后均价 70，作废后 6 件会被算成 420 元。存总额只需加减，回退按明细单价冲销，能精确对冲。
- **为什么一行一库位**：只知道「这款还有 5 件」没法拣货，拆到库位后页面既能汇总也能下钻。
- **商品下架后**：逻辑删除的商品查不出来，此时名称 / 货号 / 品牌退回入库快照，前端标「已下架」，提醒处理滞留库存。
- **聚合实现**：`QueryWrapper` + `groupBy("product_id")` + `selectMaps`，不写 XML；排序与分页在服务层内存完成（在库款式是百级规模）。
- **初始数据**：表为空时 `StockDataInitializer` 用「已入库」的单据回填一遍，受 `app.init-stock.enabled` 控制，执行顺序在入库单初始化的后面（50）。已有库存行就不再跑，避免重启把作废后的数量加回来。

### 转储单 `transfer_order` / 明细 `transfer_item`

库存管理 → 转储 页面维护的数据。一条 `transfer_order` = 一次库位间的货品转移：
把某个库位上的手办搬到另一个库位，典型场景是「上海库某款外箱破损 → 上海退货库」，
或者「上海库 → 外地仓」。

**一步生效，没有草稿态**：新建时立刻校验源库位库存、同时改掉两端库存，状态直接落 `C`。
填错了只能作废（作废把两端反向回滚），因此**不提供编辑 / 删除接口**。

`transfer_order`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `transfer_no` | varchar(50) | 转储单号，如 `ZZ202611100001`；**未删除**范围内唯一 |
| `from_warehouse_id` / `from_shelf_id` | bigint | 源库位；货架可空（空 = 未指定货架那一层） |
| `to_warehouse_id` / `to_shelf_id` | bigint | 目标库位；货架可空 |
| `status` | char(1) | `C` 已转储 / `X` 已作废 |
| `total_quantity` | int | 明细件数合计，**服务层按明细重算** |
| `total_cost` | decimal(14,2) | 明细成本合计（按源库位加权均价结转） |
| `transfer_time` | datetime | 转储时间，留空取当前时间 |
| `operator` | varchar(50) | 经办人，留空取当前登录用户姓名 |
| `remark` | varchar(500) | 转储原因 |
| 审计字段 + `deleted` | — | 来自 `BaseEntity`（逻辑删除） |

`transfer_item`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `transfer_id` | bigint | 所属转储单 `transfer_order.id` |
| `product_id` | bigint | 手办 `figure_product.id` |
| `product_name` / `product_code` | varchar | 转储时的**快照** |
| `quantity` | int | 转储数量，> 0 |
| `unit_cost` | decimal(10,2) | 结转单位成本（源库位加权均价） |
| `amount` | decimal(12,2) | 小计成本 = 数量 × 单位成本，服务层计算 |
| `remark` / `sort_no` | — | 明细备注、排序号 |

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/transfer/page` | 分页查询（单号/经办人/备注/手办名称模糊，源仓库/目标仓库/状态/日期区间过滤） | 登录 |
| GET | `/api/transfer/{id}` | 详情（含明细） | 登录 |
| GET | `/api/transfer/summary` | 统计卡（总数 + 本月单数/件数/成本） | 登录 |
| GET | `/api/transfer/dicts` | 状态字典 | 登录 |
| POST | `/api/transfer` | 新建（源减目标增，一步生效） | 管理员/主管 |
| PUT | `/api/transfer/{id}/cancel` | 作废（两端双向回滚，台账一并作废） | 管理员/主管 |

详细入参 / 出参 / 错误码见契约文档 §9（TR-01~06）。

设计说明：

- **为什么不复用入库单的 `T` 调拨类型**：单独建表才能记下「从哪到哪」这对库位。如果只写入库单，目标库位的增加和源库位的减少会被拆成两张互不关联的单子，事后无法回答「这批货是怎么搬过去的」。
- **为什么还要写两条台账**：转储本质上就是「一次出库 + 一次入库」，「出入库记录」页要能一屏看到全部库存变动。所以 `TransferService.writeFlowRecords` 会往 `inbound_order` 写 `ZZ…-OUT` / `ZZ…-IN` 两条**只读**记录（`direction` 分别 OUT / IN，`inbound_type = T`，`transfer_id` 指向本单）。这两条不能单独改 / 删 / 作废，要撤就作废整张转储单。
- **作废为什么先减目标再加源**：目标库位的货可能已经被出库卖掉。先校验、先扣目标，扣不动就整单拦下，避免出现「源库位加回了、目标库位却没货可减」的半截账。
- **源与目标不能相同**：同仓库 + 同货架（含都为「未指定货架」）会被 `1003` 挡下 —— 那不是转储，是无意义的空操作。
- **成本结转**：按源库位当前加权均价；整行转完带走该行全部成本，转部分时按比例保留 2 位，避免除不尽挂几分钱在空行上。

### 货架档案 `shelf`



库存管理 → 仓库设置 → 货架管理 页面维护的数据，一条记录 = 某个仓库下的一个货架。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 主键 |
| `shelf_code` | varchar(50) | 货架编号，如 `01-1`；**同一仓库 + 未删除**范围内唯一 |
| `warehouse_id` | bigint | 所属仓库 `warehouse.id` |
| `location` | varchar(100) | 库位信息，如 `01区-1层`，可空 |
| `status` | char(1) | `A` 正常 / `B` 维护中 / `D` 停用 |
| `remark` | varchar(255) | 状态描述 / 备注 |
| `sort_no` | int | 排序号，越小越靠前 |
| 审计字段 + `deleted` | — | 来自 `BaseEntity`（逻辑删除） |

表为空时 `ShelfDataInitializer` 会按仓库代码（3101 / 3102）关联插入 3 条初始货架，受 `app.init-shelf.enabled` 控制（默认开启，只填空表；找不到对应仓库的种子会跳过）。

设计说明：

- **为什么编号只在同一仓库内唯一**：不同城市的仓库都会用 `01-1` 这种短编号，全局唯一不现实；因此不建 UNIQUE 索引（逻辑删除还会占用索引），由 `ShelfService` 在「同仓库 + 未删除」范围内校验。
- **删除保护**：仓库下还有未删除货架时，删除仓库会被拦下并提示先删货架（`1000`），避免出现指向不存在仓库的货架。

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/shelf/page` | 分页查询（编号/库位信息模糊，仓库/状态过滤） | 登录 |
| GET | `/api/shelf/{id}` | 详情 | 登录 |
| POST | `/api/shelf` | 新增（同仓库编号唯一） | 管理员/主管 |
| PUT | `/api/shelf/{id}` | 编辑（可换仓库，按新仓库校验编号） | 管理员/主管 |
| DELETE | `/api/shelf/{id}` | 删除（逻辑删除，编号可复用） | 管理员/主管 |
| PUT | `/api/shelf/{id}/status` | 修改状态（A/B/D） | 管理员/主管 |

详细入参 / 出参 / 错误码见契约文档 §9（SHELF-01~06）。

## ACG 作品目录模块（module/acg）

左侧菜单「目录维护 → 作品目录及维护」。定位是**主数据 + 选品分析**：

1. 维护作品档案，供商品、订单等业务表作为下拉选项引用（`/api/acg/options`）；
2. 每次录入热度写一条快照，形成趋势线，用于判断「在涨还是在跌」；
3. 用热度、销量、趋势三个信号算出潜力分，配合四象限给出「哪些作品更值得投入」的结论。

> **前端页面当前只用第 1 条。** 「作品目录及维护」页已收掉热度 / 月销 / 选品潜力三列、
> 行内「录热度」「趋势」、顶部指标卡与「热度与选品分析」Tab，页面只维护作品主数据。
> 热度快照与潜力分相关的**接口、表结构、种子数据全部保留**（`ACG-08` / `ACG-09` / `ACG-12` 等），
> 以后要恢复页面入口，把前端重新接上即可。
>
> 顺带一个容易踩的点：`AcgWorkService#apply` 对 `heatScore` 是无条件赋值的，
> 编辑时不传这个字段会变成 `null`。实际不会出问题 —— 项目没配全局 `field-strategy`，
> MyBatis-Plus 默认 `NOT_NULL`，update 时 null 字段根本不进 SQL，原值保留；insert 时
> 列上是 `NOT NULL DEFAULT 0` 兜底。所以前端可以放心把三个字段从表单里摘掉。

### 数据模型

`acg_work`（作品档案）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `work_code` | varchar(50) | 作品编号，如 `ACG-001`；未删除记录中唯一 |
| `name` / `original_name` | varchar(120 / 160) | 中文名 / 原名 |
| `work_type` | varchar(20) | `ANIME` / `MANGA` / `GAME` / `NOVEL` / `MOVIE` / `OTHER` |
| `ip_owner` / `studio` / `author` | varchar(100) | 版权方 / 制作公司 / 作者 |
| `release_year` | int | 首播或发行年份 |
| `release_status` | varchar(20) | `ONGOING` 连载中 / `FINISHED` 已完结 / `UPCOMING` 待播出 |
| `heat_score` | int | 当前热度 0~100 |
| `monthly_sales` / `total_sales` | int | 近 30 天销量 / 累计销量（件） |
| `tags` | varchar(255) | 标签，逗号分隔 |
| `cover_image` | varchar(255) | 封面 URL，`/uploads/acg/...` |
| `heat_updated_at` | datetime | 热度最近更新时间 |
| `status` | tinyint | 1 可选（进入下拉）/ 0 停用 |

`acg_heat_log`（热度快照）：`work_id` + `record_date` + `heat_score` + `monthly_sales` + `remark`，同一作品同一天只保留一条（重复录入覆盖）。

### 潜力分与四象限

```
潜力分 = 热度 × 45% + 销量分 × 35% + 趋势分 × 20%
  销量分 = 本作品近 30 天销量 ÷ 全库最高月销量 × 100
  趋势分 = 50 + 热度环比涨跌幅(%) × 2（夹在 0~100）
等级：S ≥ 75 主推 / A ≥ 62 备货 / B ≥ 48 跟进 / C < 48 谨慎
```

四象限以「全库平均热度 × 平均月销」为十字线，分为 `STAR` 双高主推、`HEAT_ONLY` 高热度待转化、`SALES_ONLY` 低热度闷声卖货、`LOW` 双低谨慎。系数与阈值集中在 `AcgPotentialCalculator`，改口径只改这一个类。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/acg/page` | 分页查询（名称/原名/编号/标签模糊，类型/状态/年份/热度区间过滤） | 登录 |
| GET | `/api/acg/{id}` | 详情 | 登录 |
| GET | `/api/acg/{id}/trend` | 热度趋势（默认 90 天，可传 days） | 登录 |
| GET | `/api/acg/analysis` | 选品分析：KPI + 排行 + 四象限 + 类型分布 + 结论 | 登录 |
| GET | `/api/acg/options` | 下拉选项（仅启用作品，按热度倒序） | 登录 |
| GET | `/api/acg/types` | 类型与连载状态字典 | 登录 |
| POST | `/api/acg` | 新增（同类型下不可重名，编号唯一） | 管理员/主管 |
| PUT | `/api/acg/{id}` | 编辑 | 管理员/主管 |
| DELETE | `/api/acg/{id}` | 删除（逻辑删除，快照一并失效） | 管理员/主管 |
| PUT | `/api/acg/{id}/status` | 启用 / 停用 | 管理员/主管 |
| POST | `/api/acg/{id}/heat` | 录入热度（同日覆盖，同步当前值） | 管理员/主管 |
| POST | `/api/acg/upload` | 上传封面，落盘 `uploads/acg` | 登录 |

表为空时 `AcgDataInitializer` 写入 18 部作品 + 每部 3 条热度快照（60 天前 / 30 天前 / 今天），受 `app.init-acg.enabled` 控制（默认开启，只填空表）。**演示数据里的热度与销量是估算值**，实际使用请在页面上按真实情况录入。

详细入参 / 出参 / 错误码见契约文档 §10。

## 厂商目录模块（module/manufacturer）

左侧菜单「目录维护 → 厂商目录维护」。定位是**主数据**：维护手办 / 景品厂商（万代、BANPRESTO 眼镜厂、MegaHouse…）的厂牌 Logo、公司名称、创立时间、国家地区，供商品、入库等业务作为「厂商」下拉选项引用；停用后档案保留，**录入类下拉不再出现**（列表筛选仍可选到，便于查挂在已停用厂商上的历史数据）。

### 数据模型

`manufacturer`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `name` | varchar(120) | 公司 / 厂牌名称；未删除记录中唯一 |
| `logo` | varchar(255) | 公司厂牌 Logo URL，`/uploads/manufacturer/...` |
| `founded_date` | date | 创立时间 |
| `country` | varchar(50) | 国家 / 地区，如 日本 / 中国香港 / 美国 |
| `remark` | varchar(500) | 备注 |
| `status` | tinyint | 1 启用（进入下拉）/ 0 停用 |

> 名称不建 UNIQUE：表为逻辑删除，唯一性由 Service 在未删除记录内校验，避免删掉后同名厂商建不回来。编辑用 `LambdaUpdateWrapper` 显式 set 每一列，保证「清空 Logo / 国家 / 备注」能真正落库。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/manufacturer/page` | 分页查询（名称/国家地区模糊，国家地区/状态过滤，多种排序） | 登录 |
| GET | `/api/manufacturer/{id}` | 详情 | 登录 |
| GET | `/api/manufacturer/summary` | 统计：总数 / 启用 / 停用 / 覆盖国家地区数 | 登录 |
| GET | `/api/manufacturer/countries` | 国家地区筛选项（去重升序） | 登录 |
| GET | `/api/manufacturer/options` | 下拉选项（默认仅启用；`includeDisabled=true` 含停用，按名称升序） | 登录 |
| POST | `/api/manufacturer` | 新增（名称唯一） | 管理员/主管 |
| PUT | `/api/manufacturer/{id}` | 编辑（可清空 Logo / 国家 / 备注） | 管理员/主管 |
| DELETE | `/api/manufacturer/{id}` | 删除（逻辑删除） | 管理员/主管 |
| PUT | `/api/manufacturer/{id}/status` | 启用 / 停用 | 管理员/主管 |
| POST | `/api/manufacturer/upload` | 上传厂牌 Logo，落盘 `uploads/manufacturer` | 登录 |

表为空时 `ManufacturerDataInitializer` 写入 13 家知名厂商，受 `app.init-manufacturer.enabled` 控制（默认开启，只填空表）。演示数据的创立时间按年份占位，可在页面上改成官方信息。

详细入参 / 出参 / 错误码见契约文档 §10.6~10.8（MFG-01~MFG-10）。

---

## 供应商目录模块（module/supplier）

左侧菜单「目录维护 → 供应商目录维护」。定位是**进货渠道档案**：一条记录回答「这批货是从哪进的、谁去进的货」。它不是联系人列表，而是给入库单提供来源选项的来源库。

### 四类渠道

| 类型 | 编码 | 场景 | 额外必填 |
|---|---|---|---|
| 企业合作 | `C` | 公司对公司批发，有合同和发票，走对公账户 | — |
| 个人商户 | `I` | 个体户 / 同行个人转让，多为微信口头约定 | — |
| 电商平台 | `P` | 拼多多 / 抖音 / 淘宝 / 天猫 / 闲鱼店铺 | `platform` + 店铺名或购买地点至少一个 |
| 线下门店 | `S` | 实体店 / 漫展 / 逛街顺手买 | `purchasePlace` |

后两类的共同点是「一次性、难复购」，所以额外要求能说清「在哪买的」—— 否则事后无法追溯这批货的来源。切换类型时 Service 会清掉不属于该类型的字段，避免「企业合作里挂着拼多多平台」这种脏数据把统计口径带偏。

### 数据模型 `supplier`

| 字段 | 类型 | 说明 |
|---|---|---|
| `name` | varchar(120) | 名称：企业全称 / 个体户或店名 / 平台店铺名；未删除记录中唯一 |
| `type` | char(1) | `C` / `I` / `P` / `S` |
| `platform` | varchar(8) | 电商平台编码 `PDD`/`DY`/`TB`/`TM`/`XY`/`OTHER`，仅 `type=P` |
| `shop_name` | varchar(120) | 平台店铺名，仅 `type=P` |
| `purchase_place` | varchar(200) | 购买地点（商场 / 门店 / 展会），`type=P` 或 `S` |
| `buyer_id` / `buyer_name` | bigint / varchar(50) | 责任人及其姓名**快照**（实际经手买货的人） |
| `contact_name` / `contact_phone` | varchar(60) / varchar(30) | 对方联系人 / 电话 |
| `province` / `city` / `district` | varchar(50) | 省 / 市 / 区县，**拆三段存** |
| `address` | varchar(200) | 详细门牌，脱敏时整段隐藏 |
| `tax_no` | varchar(50) | 纳税人识别号 |
| `remark` | varchar(500) | 备注 |
| `status` | tinyint | 1 启用（进入入库单下拉）/ 0 停用 |

> 地址拆省 / 市 / 区县三段：脱敏要求「只精确到区县」。只存一整串地址就得用正则去猜哪里是区县，遇到开发区、直辖市的写法很容易猜错；拆开存直接丢掉第四段即可，不依赖行政区划库。
> `buyer_name` 冗余快照：用户改名或离职后，历史记录仍显示「当时是谁去进的货」。
> 名称不建 UNIQUE（逻辑删除会长期占用索引），可空字段全部 `FieldStrategy.ALWAYS` + 编辑走 `LambdaUpdateWrapper.set()`，保证「清空电话 / 地址」能真正落库。

### 脱敏（本模块的重点）

供应商是外部合作方，联系方式属于对方个人信息，不能让全员随便看。**脱敏在后端出口做**，前端只做展示 —— 前端遮罩挡不住 F12 看响应。

- **可见明文**：主管级及以上，或该记录的 `buyerId` 本人。其余人拿到打码值，`masked=true`。
- **规则**：名称留前 2 字、联系人保姓、电话保前 3 后 4、详细地址与税号整段 `****`、`fullAddress` 只到区县。
- **三个出口同一口径**：列表 `SUP-01`、详情 `SUP-05`、下拉 `SUP-04` 全部走 `SupplierConverter`。下拉最容易漏 —— 它若返回全名，翻页就能还原全部名单。
- **侧信道防护**：非主管级的 `keyword` 不匹配 `contactName` / `contactPhone`，否则逐位试探就能还原完整号码。
- **可见与可改同口径**：`canEdit` / `canDelete` 直接等于「能否看明文」。

完整规则见契约文档 §1.7。

### 权限

| 操作 | 权限 |
|---|---|
| 查询 / 详情 / 统计 / 字典 / 下拉 | 任意登录用户（敏感字段打码） |
| 新增 | 任意登录用户；**非主管级只能把自己设为责任人** |
| 编辑 / 删除 | 本人或主管级及以上（打码记录改了返回 `403`） |
| 启用 / 停用 | 主管级及以上（影响全员的入库单下拉） |

> 执行级也能录，是因为采购经手人往往就是执行级员工；不让他录就只能事后补，责任人字段会失真。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/supplier/page` | 分页查询（关键字/类型/平台/状态/责任人 + 排序） | 登录（脱敏） |
| GET | `/api/supplier/summary` | 统计：总数 / 启用 / 四类渠道各多少 | 登录 |
| GET | `/api/supplier/dicts` | 字典：渠道类型 / 电商平台 / 启停状态 | 登录 |
| GET | `/api/supplier/options` | 下拉选项（默认仅启用；名称脱敏） | 登录（脱敏） |
| GET | `/api/supplier/{id}` | 详情（脱敏） | 登录（脱敏） |
| POST | `/api/supplier` | 新增（名称唯一 + 类型校验） | 登录（非主管只能填自己） |
| PUT | `/api/supplier/{id}` | 编辑（可清空字段） | 本人/主管 |
| DELETE | `/api/supplier/{id}` | 删除（逻辑删除） | 本人/主管 |
| PUT | `/api/supplier/{id}/status` | 启用 / 停用 | 主管 |

### 与入库单的联动

`inbound_order` 新增 `supplier_id`，`supplier` 改为名称快照。`InboundService#applySupplier` 的规则：

1. 传了 `supplierId` → 从目录取当前名称写入 `supplier` 快照，请求里的 `supplier` 被忽略；目录不存在返回 `1001`。
2. 只传 `supplier` → 按自由文本存，用于「漫展现场 / 逛街顺手买」这类不入目录的一次性来源。
3. 出库方向 → 两者都清 `null`。

这样历史单据不依赖目录档案是否还在（档案删了、单据上的名称仍然在），同时主路径又能保证名称口径统一。

### 初始化

`SupplierDataInitializer`（`@Order(60)`，排在仓库 5 → 货架 20 → 手办 30 → 入库单 40 → 库存 50 之后）在 `supplier` 表为空时写入 8 条演示渠道，覆盖四类场景，责任人统一挂管理员，电话用 `1380000000x` 假号。受 `app.init-supplier.enabled` 控制（默认开启，只填空表）。

详细入参 / 出参 / 错误码见契约文档 §10.9~10.11（SUP-01~SUP-09）。

---

## 个人消息模块（module/message）

入口在**右上角用户菜单 → 个人消息**，不占左侧菜单。点开后是右侧抽屉，定位是站内消息中心：

1. 集中承接审批、订单、库存、系统四类提醒（`msgType` 是可扩展的 varchar，加类型只改枚举不改表）；
2. 未读数由 `GET /api/message/summary` 一次性给出，头像红点、菜单徽标与页面统计共用，前端 60 秒轮询；
3. 每条消息带 `bizUrl`，点「去处理」会标记为已处理并直接跳到对应业务页面，形成「看到 → 去办」的闭环。

### 数据模型 `sys_message`

| 字段 | 类型 | 说明 |
|---|---|---|
| `title` / `content` | varchar(120 / 1000) | 标题 / 正文 |
| `msg_type` | varchar(20) | `APPROVAL` 审批 / `ORDER` 订单 / `INVENTORY` 库存 / `SYSTEM` 系统 |
| `biz_type` / `biz_id` | varchar(30) / bigint | 来源单据类型与 ID |
| `biz_url` | varchar(255) | 「去处理」跳转的前端路由，为空表示纯通知 |
| `receiver_id` | bigint | 接收人（`sys_user.id`），所有接口只查当前登录人 |
| `sender_id` / `sender_name` | bigint / varchar(50) | 发送人及其姓名快照 |
| `priority` | char(1) | `N` 普通 / `U` 紧急 |
| `status` | char(1) | `U` 未读 / `R` 已读 / `H` 已处理 |
| `read_time` / `handle_time` | datetime | 首次读取时间 / 处理完成时间 |
| `handle_remark` | varchar(255) | 处理备注 |

### 状态流转

```
U 未读 ──查看详情 / 标记已读──> R 已读 ──去处理──> H 已处理（终态）
```

已处理是终态，前端对 `handled=true` 的消息不再显示「去处理」，避免重复办同一件事。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/message/page` | 分页查询我的消息（类型 / 状态 / 优先级 / 关键字） | 登录 |
| GET | `/api/message/summary` | 未读统计（总数 / 未读 / 紧急未读 / 已处理 / 按类型） | 登录 |
| GET | `/api/message/types` | 消息类型字典 | 登录 |
| GET | `/api/message/{id}` | 详情（未读自动置为已读） | 登录 |
| PUT | `/api/message/{id}/read` | 标记已读（幂等） | 登录 |
| PUT | `/api/message/read-all` | 全部标为已读，可只处理某一类型 | 登录 |
| PUT | `/api/message/{id}/handle` | 处理完成，可带处理备注 | 登录 |
| DELETE | `/api/message/{id}` | 删除（逻辑删除） | 登录 |
| POST | `/api/message` | 手工发消息 | 管理员 / 主管 |

### 给其他模块推消息

审批流、订单、库存预警不要直接写表，统一调用：

```java
messageService.push(MessagePush.ofBiz(
        receiverId, "入库单待审批", "单号 RK20261106001，共 86 件",
        MessageDict.TYPE_APPROVAL, "INBOUND", inboundId, "/stock/inbound"));
```

`push` 供内部流程调用，不做角色校验，只兜底非法类型与空标题（标题为空返回 `1003`）。
表为空时 `MessageDataInitializer` 会给管理员生成 8 条演示消息（4 未读 / 2 已读 / 2 已处理），受 `app.init-message.enabled` 控制，只填空表。

详细入参 / 出参 / 错误码见契约文档 §11。


## 工作台与个人待办模块（module/work）

页面：**工作台**（`/home`）。首页按角色分流：

| 角色 | 登录后首页 | 左侧菜单 |
|---|---|---|
| `GM` 总经理、`SALES_MANAGER` 销售主管 | `/dashboard` 数据概览 | 工作台 + 数据概览 |
| `ADMIN` 管理员 | `/home` 工作台 | 工作台 + 数据概览（可查看看板，方便核对数据） |
| 其他主管 / 专员 | `/home` 工作台 | 只有工作台 |

分流在前端路由守卫里做（`front/src/utils/role.ts` 的 `homePathFor` / `canViewDashboard`）：无权角色直接访问 `/dashboard` 会被 `replace` 回 `/home`，浏览器后退也不会反复弹回。后端不拦 `/dashboard`（它只是前端页面），页面用到的数据接口本身已有各自权限。

工作台一屏由三块组成，数据来自两个模块：

1. **今日工作计划**（`work_todo`，本模块）：快速输入框回车即建、勾选完成、悬停删除，顶部圆环是今日完成率；
2. **待办事项**（`sys_message`）：最近 20 条里筛出「还没处理」的（未读 + 已读未处理），点「去处理」跳业务页；
3. **常用入口**：手办、入库、货架、订单、物流查询、个人消息。

### 数据模型 `work_todo`

| 字段 | 类型 | 说明 |
|---|---|---|
| `user_id` | bigint | 归属员工（`sys_user.id`），所有接口只操作当前登录人 |
| `title` / `content` | varchar(120 / 500) | 标题 / 补充说明 |
| `plan_date` | date | 计划日期，工作台只展示当天，昨天的未完成计入「逾期」 |
| `priority` | char(1) | `H` 高 / `N` 普通 / `L` 低 |
| `status` | char(1) | `P` 待办 / `D` 已完成 |
| `finish_time` | datetime | 完成时间；状态改回 `P` 时清空 |
| `sort_no` | int | 排序号，越小越靠前 |

表为空时 `TodoDataInitializer` 给管理员写 6 条演示待办（含 1 条昨天未完成，用来演示逾期），受 `app.init-todo.enabled` 控制，只填空表。

### 与「个人消息」的分工

| | `sys_message` | `work_todo` |
|---|---|---|
| 谁产生 | 别人推送（审批 / 订单 / 库存 / 系统） | 自己记下来 |
| 结束状态 | `H` 已处理 | `D` 已完成 |
| 展示位置 | 工作台右栏 + 右上角消息抽屉 | 工作台左栏 |

两者并排展示但互不生成：消息点「去处理」不会自动建待办，避免系统臆测「谁该干什么」。

### 接口

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/todo/today` | 今日待办 + 统计（总数 / 完成 / 未完成 / 逾期 / 完成率） | 登录 |
| GET | `/api/todo/page` | 分页查询我的待办（日期区间 / 状态 / 优先级 / 关键字） | 登录 |
| GET | `/api/todo/dicts` | 优先级与状态字典 | 登录 |
| GET | `/api/todo/{id}` | 详情 | 登录 |
| POST | `/api/todo` | 新增（不传日期默认今天） | 登录 |
| PUT | `/api/todo/{id}` | 编辑（不含状态） | 登录 |
| PUT | `/api/todo/{id}/status` | 勾选 / 取消完成 | 登录 |
| DELETE | `/api/todo/{id}` | 删除（逻辑删除） | 登录 |

两个实现注意点：

- **`content` / `finish_time` 必须加 `@TableField(updateStrategy = ALWAYS)`**：MyBatis-Plus 默认跳过 null 字段，「清空说明」和「取消完成后清掉完成时间」会被静默忽略。
- **排序在 Service 里统一**：未完成在前 → 优先级 → `sortNo` → 新建的在前（`id` 倒序），保证刚记下的事不会沉到列表底部。

详细入参 / 出参 / 错误码见契约文档 §12。
