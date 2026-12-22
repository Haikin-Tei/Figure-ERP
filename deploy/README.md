# Figure-ERP 环境与发布

项目有三套**完全隔离**的环境：开发（dev）、测试（test）、生产（prod）。
三套环境各有独立的前端入口、后端端口、数据库、上传目录与日志目录，互不影响。

> **当前状态（2026-12-22 起）：只保留开发环境 dev。**
> test 测试、prod 生产已暂时关闭：服务已停止（8081/8088、8082/8089 无监听）；
> `deploy/env/test.env`、`deploy/env/prod.env` 中设了 `ENV_ENABLED=0`，
> `deploy.sh` / `build.sh` / `start.sh` / `init-db.sh` / `smoke.cjs` 会直接报「环境已关闭」并退出；
> 两套环境的环境配置、数据库（`figure_erp_test` / `figure_erp_prod`）与 `release/test`、`release/prod` 产物都保留。
> `./deploy/stop.sh`、`./deploy/status.sh` 仍可正常使用（兜底停止 / 查看关闭状态）。
>
> **重新启用**：把 `deploy/env/<env>.env` 里的 `ENV_ENABLED=0` 改成 `1`，然后执行 `./deploy/deploy.sh test` 或 `./deploy/deploy.sh prod` 即可（不用改其它配置）。

## 一、环境一览

| 环境 | 状态 | 用途 | 前端入口 | 后端端口 | 数据库 | 上传目录 | 日志 | 后端配置 |
|---|---|---|---|---|---|---|---|---|
| **dev 开发** | 启用 | 日常开发、热更新 | http://localhost:5173 | 8080 | `figure_erp` | `server/uploads` | `logs/` | `application-dev.yml` |
| **test 测试** | 已关闭 | 发布前验收、联调 | http://localhost:8088 | 8081（仅本机） | `figure_erp_test` | `deploy/data/test/uploads` | `logs/test/` | `application-test.yml` |
| **prod 生产** | 已关闭 | 正式对外运行 | http://localhost:8089 | 8082（仅本机） | `figure_erp_prod` | `deploy/data/prod/uploads` | `logs/prod/` | `application-prod.yml` |

- **开发环境**保持原样：`./dev.sh` 启动、`./stop.sh` 停止（Vite 热更新 + `spring-boot:run`）。
- **测试 / 生产环境**是「发布形态」：后端跑打包好的 jar（`release/<env>/figure-erp-server.jar`），
  前端跑 `vite build` 产物（`release/<env>/web/`），由 `deploy/serve.cjs` 同时托管静态资源并反向代理
  `/api`、`/uploads` 到本环境后端（等价于真实服务器上的 Nginx，本机没有 Nginx / Docker，所以用零依赖 Node 脚本模拟）。
- 两套发布环境的差异：

| 项目 | test 测试环境 | prod 生产环境 |
|---|---|---|
| 前端徽标 | 登录页 + 顶栏显示橙色「测试环境」 | 显示红色「生产环境」 |
| 接口文档 Swagger | 开启（`/swagger-ui.html`） | 关闭 |
| SQL 日志 | 关闭 | 关闭 |
| 初始数据 | 与开发一致，带全套演示数据 | 只初始化基础主数据（管理员 / 仓库 / 货架 / 物流价格表 / 作品 / 厂商），**不写演示业务数据** |
| 数据库重置 | 支持 `--reset-db` 清空重建 | 禁止重置 |
| 配置口令 | `deploy/env/test.env` | `deploy/env/prod.env`（无默认口令，必须显式配置） |

## 二、常用命令

所有命令都在项目根目录执行：

```bash
./deploy/deploy.sh test            # 一键发布到测试环境：停旧 → 构建 → 建库/检查 → 启动 → 冒烟检查（当前已关闭，会提示并退出）
./deploy/deploy.sh prod            # 一键发布到生产环境（流程同上；当前已关闭）
./deploy/deploy.sh test --skip-build   # 不重新构建，直接用 release/test 现有产物重启
./deploy/deploy.sh test --reset-db     # 重建测试库（清空测试数据）后发布；生产禁止

./deploy/build.sh test             # 只构建发布包到 release/test（prod 同理）
./deploy/start.sh test             # 只启动（用现有 release/test 产物）
./deploy/stop.sh test              # 停止测试环境（关闭状态下仍可用作兜底）
./deploy/stop.sh prod              # 停止生产环境
./deploy/stop.sh all               # 停止 test + prod（开发环境用根目录 ./stop.sh）
./deploy/status.sh                 # 查看状态：dev 运行情况 + test / prod 是否关闭
./deploy/init-db.sh test           # 只初始化 / 检查测试库（首次建库、导入 schema.sql）
node deploy/smoke.cjs test         # 单独跑某环境的冒烟检查
```

**推荐的发布流程**（重新启用 test / prod 后）：先在开发环境改完 → `./deploy/deploy.sh test` 发布到测试环境验收 →
验收没问题再 `./deploy/deploy.sh prod` 发布到生产环境。两个环境用的是同一套源码，
只是构建时前端环境变量（`.env.test` / `.env.production`）和启动 profile 不同。

**环境开关 `ENV_ENABLED`**：写在 `deploy/env/<env>.env` 里，`1` = 启用（默认，缺省也按启用处理），`0` = 关闭。
关闭后 `build.sh` / `deploy.sh` / `start.sh` / `init-db.sh` 会在加载配置后直接退出并提示，`smoke.cjs` 也会提示环境已关闭；
`stop.sh` 与 `status.sh` 不受开关限制（用于停止残留进程、查看「已关闭」状态）。

> 注意：如果在 AI 助手的沙箱终端里执行 `deploy.sh` / `start.sh`，会话结束后进程可能被一起清理
> （与 `dev.sh` 顶部说明的原因相同）。想长期运行，请在你自己的「终端」窗口里执行
> `./deploy/start.sh test` 或 `./deploy/deploy.sh test`。

## 三、首次配置

`deploy/env/test.env` 与 `deploy/env/prod.env` 含数据库口令、JWT 密钥，**已加入 `.gitignore`，不会提交**；
仓库里只保留模板 `*.env.example`。新机器上：

```bash
cp deploy/env/test.env.example deploy/env/test.env
cp deploy/env/prod.env.example deploy/env/prod.env
# 按实际修改 DB_*、JWT_SECRET、ADMIN_INIT_PASSWORD
```

主要变量：

| 变量 | 说明 |
|---|---|
| `ENV_ENABLED` | 环境开关：`1` 启用（默认）/ `0` 关闭；关闭后 `build / deploy / start / init-db` 拒绝执行，配置与数据库保留 |
| `APP_PORT` / `WEB_PORT` / `WEB_HOST` | 后端端口 / 前端入口端口 / 前端监听地址（默认 `0.0.0.0`，局域网可访问） |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USERNAME` / `DB_PASSWORD` | 该环境独享的数据库连接 |
| `JWT_SECRET` | JWT 签名密钥，每个环境独立；生产务必用随机长串（`openssl rand -hex 32`） |
| `ADMIN_INIT_PASSWORD` | 该环境**首次建库**时创建 `admin` 账号的密码（之后改密码请到页面改，这个变量不再生效） |
| `APP_CORS_ALLOWED_ORIGIN_PATTERNS` | 允许跨域的前端地址；同源代理部署时浏览器不会跨域，一般不用改 |
| `JAVA_OPTS` | JVM 参数，默认 `-Xms256m -Xmx512m`（生产模板为 `-Xms512m -Xmx1g`） |

当前本机已生成好 `test.env` / `prod.env`（不进 git），管理员账号均为 `admin`，初始密码取对应文件的
`ADMIN_INIT_PASSWORD`（当前：测试环境 `admin123`，生产环境见 `deploy/env/prod.env`）。
该密码只在首次建库创建管理员时生效，之后请到页面修改密码；上线后建议把生产环境该变量清空或改掉。

## 四、目录结构

```
deploy/
├── README.md                  # 本文件
├── env/
│   ├── test.env.example       # 测试环境变量模板（提交 git）
│   ├── prod.env.example       # 生产环境变量模板（提交 git）
│   ├── test.env               # 本机测试环境实际配置（不进 git）
│   └── prod.env               # 本机生产环境实际配置（不进 git）
├── lib/common.sh              # 公共函数：加载 env、启停进程、健康检查
├── init-db.sh                 # 建库 + 导入 server/db/schema.sql
├── build.sh                   # 构建 release/<env>/（后端 jar + 前端 dist）
├── deploy.sh                  # 一键发布
├── start.sh / stop.sh         # 启动 / 停止
├── status.sh                  # 三套环境状态
├── smoke.cjs                  # 发布后冒烟检查
├── serve.cjs                  # 静态托管 + /api、/uploads 反向代理（本地版 Nginx）
├── nginx/figure-erp.conf      # 真实服务器 Nginx 参考配置
└── data/<env>/                # 运行时数据：uploads/、run/*.pid（不进 git）

release/<env>/                 # 构建产物（不进 git）
├── figure-erp-server.jar
├── web/
└── build-info.json
```

## 五、数据与日志

- 各环境的库、上传文件、日志全部隔离：
  - 开发库 `figure_erp`、测试库 `figure_erp_test`、生产库 `figure_erp_prod`；
  - 上传文件分别落在 `server/uploads`、`deploy/data/test/uploads`、`deploy/data/prod/uploads`；
  - 日志：`logs/test/app.log`（应用日志）、`logs/test/server.out`（启动输出）、`logs/test/web.log`（静态代理）。
- `init-db.sh` 只在库不存在或没有表时导入 `server/db/schema.sql`；已有库会跳过建表并提示。
  **后续如果有表结构变更**（`schema.sql` 末尾的增量 SQL / ALTER），需要对已存在的测试库、生产库手工执行对应增量语句。
- 测试环境想从干净数据重来：`./deploy/deploy.sh test --reset-db`（会 DROP 测试库再重建并写入演示数据）。
- 生产环境只初始化基础主数据：`init-admin`、`init-logistics`（价格表）、`init-warehouse`、`init-shelf`、
  `init-acg`、`init-manufacturer`；其余 `init-*` 在 `application-prod.yml` 里全部关闭。
  如果生产库也需要某类演示数据，改对应开关后重启即可（只填空表）。

## 六、真正发布到服务器时

本地这套脚本可以直接搬到 Linux 服务器（需要 JDK 21、Node 20+、MySQL、Maven 依赖可联网或已缓存），
也可以按下面的方式换成标准 Nginx + 进程守护：

1. 把项目放到 `/opt/figure-erp`，按上面「首次配置」准备 `deploy/env/prod.env`（数据库换成正式库，`APP_CORS_ALLOWED_ORIGIN_PATTERNS` 填正式域名）；
2. 执行 `./deploy/build.sh prod`，产物在 `release/prod/`；
3. 用 `deploy/nginx/figure-erp.conf` 配置 Nginx（前端 `root` 指向 `release/prod/web`，`/api/`、`/uploads/` 反代到 `127.0.0.1:8082`）；
4. 后端用 `java -jar release/prod/figure-erp-server.jar --spring.profiles.active=prod` 启动，
   或用 systemd 托管（`WorkingDirectory` 设为独立数据目录，保证上传文件与 jar 分离）；
5. 生产环境建议：`APP_PORT` 只监听 `127.0.0.1`（由 Nginx 对外）、开启 HTTPS、定期备份 `figure_erp_prod` 库与上传目录。
