#!/usr/bin/env bash
# ============================================================
# Figure-ERP 环境公共函数（deploy/ 下所有脚本共用）
#
# 三套环境完全隔离：
#   dev   开发环境  前端 5173（Vite 热更新） 后端 8080  库 figure_erp       上传 server/uploads
#   test  测试环境  前端 8088（静态+代理）   后端 8081  库 figure_erp_test  上传 deploy/data/test/uploads
#   prod  生产环境  前端 8089（静态+代理）   后端 8082  库 figure_erp_prod  上传 deploy/data/prod/uploads
# 当前只保留开发环境 dev：test / prod 在各自 env 文件中设了 ENV_ENABLED=0 暂时关闭
# （端口不运行；配置、数据库、release 发布产物保留，改回 ENV_ENABLED=1 即可恢复发布）
# ============================================================

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
SERVER_DIR="$ROOT_DIR/server"
FRONT_DIR="$ROOT_DIR/front"
RELEASE_DIR="$ROOT_DIR/release"
LOG_DIR="$ROOT_DIR/logs"

# 剥离 WorkBuddy 沙箱注入（原因见根目录 dev.sh 顶部说明）
unset NODE_OPTIONS 2>/dev/null || true

say() { printf '%s\n' "$*"; }
die() { printf '错误：%s\n' "$*" >&2; exit 1; }

# 校验并返回环境名（test / prod）
usage_env() {
  local script="$1" env="${2:-}"
  case "$env" in
    test|prod) printf '%s' "$env" ;;
    *) die "请指定环境：test 或 prod（用法：$script <test|prod>）" ;;
  esac
}

# 检查环境是否启用：env 文件中 ENV_ENABLED=0 表示已关闭（缺省为 1 启用）
#   build / deploy / start / init-db 在 load_env 后调用；stop.sh、status.sh 不调用，仍可兜底停服务与看状态
ensure_env_enabled() {
  local env="$1"
  if [ "${ENV_ENABLED:-1}" = "0" ]; then
    die "${env} 环境已关闭（deploy/env/${env}.env 中 ENV_ENABLED=0），当前仅启用开发环境 dev（./dev.sh）。如确需使用，把该文件的 ENV_ENABLED 改回 1 后执行 ./deploy/deploy.sh ${env}"
  fi
}

env_file() { printf '%s/env/%s.env' "$DEPLOY_DIR" "$1"; }
env_data_dir() { printf '%s/data/%s' "$DEPLOY_DIR" "$1"; }
env_run_dir() { printf '%s/data/%s/run' "$DEPLOY_DIR" "$1"; }
env_log_dir() { printf '%s/%s' "$LOG_DIR" "$1"; }

# 读取 deploy/env/<env>.env 并导出为环境变量，同时算好该环境的路径
load_env() {
  local env="$1" file
  file="$(env_file "$env")"
  [ -f "$file" ] || die "缺少环境配置文件 ${file}（可复制 ${file}.example 后填写）"

  # 默认启用；若 env 文件写了 ENV_ENABLED=0 则覆盖为关闭（每次 load 前重置，避免串环境）
  ENV_ENABLED=1
  export ENV_ENABLED

  set -a
  # shellcheck disable=SC1090
  . "$file"
  set +a

  : "${APP_PORT:?$file 缺少 APP_PORT}"
  : "${WEB_PORT:?$file 缺少 WEB_PORT}"
  : "${DB_HOST:?$file 缺少 DB_HOST}"
  : "${DB_PORT:?$file 缺少 DB_PORT}"
  : "${DB_NAME:?$file 缺少 DB_NAME}"
  : "${DB_USERNAME:?$file 缺少 DB_USERNAME}"
  case "$DB_NAME" in
    *[!A-Za-z0-9_]*) die "DB_NAME 只能包含字母、数字、下划线：$DB_NAME" ;;
  esac

  APP_ENV="$env"
  WEB_HOST="${WEB_HOST:-0.0.0.0}"
  JAVA_OPTS="${JAVA_OPTS:--Xms256m -Xmx512m}"

  # 后端工作目录固定为 deploy/data/<env>，相对路径 uploads 即该目录下的 uploads/
  APP_WORK_DIR="$(env_data_dir "$env")"
  APP_LOG_FILE="$LOG_DIR/$env/app.log"
  SERVER_OUT_LOG="$LOG_DIR/$env/server.out"
  WEB_OUT_LOG="$LOG_DIR/$env/web.log"
  SERVER_PID_FILE="$DEPLOY_DIR/data/$env/run/server.pid"
  WEB_PID_FILE="$DEPLOY_DIR/data/$env/run/web.pid"
  APP_JAR="$RELEASE_DIR/$env/figure-erp-server.jar"
  WEB_ROOT="$RELEASE_DIR/$env/web"

  export APP_ENV APP_LOG_FILE
}

# ---------------- 进程 / 端口 ----------------

port_pids() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN -t 2>/dev/null || true
}

pid_alive() {
  [ -n "${1:-}" ] && kill -0 "$1" 2>/dev/null
}

pid_cwd() {
  lsof -p "$1" 2>/dev/null | awk '$4=="cwd"{print $NF; exit}'
}

# 只停止「工作目录属于本项目」的进程，避免误杀占用同端口的其他项目
stop_port_pids() {
  local port="$1" label="$2" pid cwd found=0 i=0
  for pid in $(port_pids "$port"); do
    cwd="$(pid_cwd "$pid")"
    case "$cwd" in
      "$ROOT_DIR"|"$ROOT_DIR"/*)
        say "  停止 ${label}（PID ${pid}，端口 ${port}）"
        kill "$pid" 2>/dev/null || true
        found=1
        ;;
      *)
        say "  跳过端口 $port 上的 PID ${pid}：工作目录是 ${cwd:-未知}，属于其他项目"
        ;;
    esac
  done
  [ "$found" = 1 ] || return 0

  while [ "$i" -lt 10 ] && [ -n "$(port_pids "$port")" ]; do
    sleep 1
    i=$((i + 1))
  done
  for pid in $(port_pids "$port"); do
    cwd="$(pid_cwd "$pid")"
    case "$cwd" in
      "$ROOT_DIR"|"$ROOT_DIR"/*)
        say "  PID $pid 未响应 SIGTERM，强制结束"
        kill -9 "$pid" 2>/dev/null || true
        ;;
    esac
  done
}

# 先按 pid 文件停，再按端口兜底（防 pid 文件丢失 / 进程换过 PID）
stop_one() {
  local label="$1" pidfile="$2" port="$3" pid i=0
  if [ -f "$pidfile" ]; then
    pid="$(cat "$pidfile" 2>/dev/null || true)"
    if pid_alive "$pid"; then
      say "  停止 ${label}（PID ${pid}）"
      kill "$pid" 2>/dev/null || true
      while [ "$i" -lt 10 ] && pid_alive "$pid"; do
        sleep 1
        i=$((i + 1))
      done
      if pid_alive "$pid"; then
        say "  PID $pid 未响应 SIGTERM，强制结束"
        kill -9 "$pid" 2>/dev/null || true
      fi
    fi
    rm -f "$pidfile"
  fi
  stop_port_pids "$port" "$label"
}

stop_env() {
  local env="$1"
  load_env "$env"
  stop_one "$env 后端" "$SERVER_PID_FILE" "$APP_PORT"
  stop_one "$env 前端" "$WEB_PID_FILE" "$WEB_PORT"
}

wait_http() {
  local url="$1" name="$2" limit="$3" log="$4" i=0
  while [ "$i" -lt "$limit" ]; do
    if curl -fsS -o /dev/null --max-time 3 "$url" 2>/dev/null; then
      say "  $name 就绪"
      return 0
    fi
    sleep 1
    i=$((i + 1))
  done
  say "  ${name}启动超时（${limit}s），最近日志："
  tail -n 20 "$log" 2>/dev/null | sed 's/^/    /'
  return 1
}

# 启动某环境的后端 + 前端静态代理（要求 release/<env> 已构建好）
start_env() {
  local env="$1"
  load_env "$env"

  [ -f "$APP_JAR" ] || die "找不到后端发布包 ${APP_JAR}，请先执行 ./deploy/build.sh $env 或 ./deploy/deploy.sh $env"
  [ -f "$WEB_ROOT/index.html" ] || die "找不到前端发布包 $WEB_ROOT/index.html，请先执行 ./deploy/build.sh $env 或 ./deploy/deploy.sh $env"

  mkdir -p "$(env_run_dir "$env")" "$APP_WORK_DIR/uploads" "$(env_log_dir "$env")"

  say "  启动 $env 后端（端口 ${APP_PORT}，库 ${DB_NAME}，工作目录 deploy/data/${env}）"
  (
    cd "$APP_WORK_DIR" || exit 1
    nohup java $JAVA_OPTS -jar "$APP_JAR" \
      --spring.profiles.active="$env" \
      --server.port="$APP_PORT" \
      > "$SERVER_OUT_LOG" 2>&1 &
    echo $! > "$SERVER_PID_FILE"
  ) || die "后端进程启动失败"

  say "  启动 $env 前端（端口 ${WEB_PORT}，静态目录 release/$env/web）"
  (
    cd "$ROOT_DIR" || exit 1
    nohup node "$DEPLOY_DIR/serve.cjs" \
      --env "$env" \
      --root "$WEB_ROOT" \
      --host "$WEB_HOST" \
      --port "$WEB_PORT" \
      --api "http://127.0.0.1:$APP_PORT" \
      > "$WEB_OUT_LOG" 2>&1 &
    echo $! > "$WEB_PID_FILE"
  ) || die "前端进程启动失败"

  wait_http "http://127.0.0.1:$APP_PORT/api/system/health" "$env 后端" 120 "$SERVER_OUT_LOG" || return 1
  wait_http "http://127.0.0.1:$WEB_PORT/healthz" "$env 前端" 30 "$WEB_OUT_LOG" || return 1
  return 0
}
