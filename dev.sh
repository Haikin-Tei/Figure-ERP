#!/usr/bin/env bash
#
# Figure-ERP 本地一键启动 / 重启
#
#   用法：在本机「终端」里执行  ./dev.sh
#
# 为什么不用 WorkBuddy 的后台任务跑 dev server：
#   通过助手启动的进程会被注入沙箱 broker 客户端，它的「执行凭证」有生命周期。
#   关机、睡眠唤醒或 WorkBuddy 重启后凭证失效，但 node 进程还活着、端口还占着，
#   于是所有请求返回 500，页面弹出：
#     execution capability 已过期  at validateBrokerHandshakeResponse (...broker-ipc-client.cjs)
#   这个脚本在你自己的 shell 里启动服务，不经过沙箱，不会再出现该错误。
#
set -u

# 剥离 WorkBuddy 沙箱注入。
# 助手启动的 node 进程会被塞进 NODE_OPTIONS=--require=.../node-language-shim.cjs，
# 这个 shim 启动时要用 broker 的 execution capability 做握手，关机 / 睡眠唤醒后凭证失效，
# 表现就是端口还在监听、请求全 500，页面弹 validateBrokerHandshakeResponse 报错。
# 只清 NODE_OPTIONS 即可：其余 CODEBUDDY_* 变量是 shim 自己读的，而 mkdir / lsof 等
# 外部命令依赖它们，清多了反而会让这些命令在沙箱里失效。
unset NODE_OPTIONS

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FRONT_DIR="$ROOT/front"
SERVER_DIR="$ROOT/server"
LOG_DIR="$ROOT/logs"
PORT_FRONT=5173
PORT_SERVER=8080

mkdir -p "$LOG_DIR" || { printf '无法创建日志目录：%s\n' "$LOG_DIR" >&2; exit 1; }

say() { printf '%s\n' "$*"; }

port_pids() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN -t 2>/dev/null || true
}

pid_cwd() {
  lsof -p "$1" 2>/dev/null | awk '$4=="cwd"{print $NF; exit}'
}

# 只停止「工作目录属于本项目」的进程，避免误杀同样占用 5173 的其他项目
stop_project_port() {
  local port="$1" expect="$2" quiet="${3:-}" pid cwd found=0 i=0
  for pid in $(port_pids "$port"); do
    cwd="$(pid_cwd "$pid")"
    case "$cwd" in
      "$expect"|"$expect"/*)
        say "  停止 PID=${pid}（${expect}）"
        kill "$pid" 2>/dev/null || true
        found=1
        ;;
      *)
        say "  跳过 PID=${pid}：工作目录是 ${cwd:-未知}，属于其他项目"
        ;;
    esac
  done

  if [ "$found" = 0 ]; then
    [ -n "$quiet" ] || say "  端口 ${port} 上没有本项目的进程"
    return 0
  fi

  # SIGTERM 有时杀不掉：Vite 的事件循环卡死后会忽略 TERM，表现为端口还在监听、
  # 但请求一个字节都不返回（浏览器一直转圈 / 前端页面白屏）。等 5 秒还不退就补 SIGKILL。
  while [ "$i" -lt 5 ] && [ -n "$(port_pids "$port")" ]; do
    sleep 1
    i=$((i + 1))
  done
  if [ -n "$(port_pids "$port")" ]; then
    for pid in $(port_pids "$port"); do
      cwd="$(pid_cwd "$pid")"
      case "$cwd" in
        "$expect"|"$expect"/*)
          say "  PID=${pid} 未响应 SIGTERM，强制结束"
          kill -9 "$pid" 2>/dev/null || true
          ;;
      esac
    done
    sleep 1
  fi
}

wait_port_free() {
  local port="$1" i=0
  while [ "$i" -lt 12 ]; do
    [ -z "$(port_pids "$port")" ] && return 0
    sleep 1
    i=$((i + 1))
  done
  return 0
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
  tail -n 15 "$log" 2>/dev/null | sed 's/^/    /'
  return 1
}

say "=============================================="
say " Figure-ERP 本地启动"
say "=============================================="

say ""
say "[1/4] 清理旧进程"
stop_project_port "$PORT_SERVER" "$SERVER_DIR"
# 前端要把顺延端口一起清：上次启动如果因 5173 被占用跑到了 5174/5175，
# 这些进程不清掉就会一直占着端口，下次又顺延，越跑越乱。
for p in "$PORT_FRONT" 5174 5175 5176; do
  stop_project_port "$p" "$FRONT_DIR" quiet
done
wait_port_free "$PORT_SERVER"
wait_port_free "$PORT_FRONT"

if [ -n "$(port_pids "$PORT_FRONT")" ]; then
  say ""
  say "  注意：5173 仍被其他项目占用（通常是 stock-analyzer）。"
  say "  本项目会绑定到 IPv6，请用 http://localhost:5173 访问，不要用 127.0.0.1。"
fi

say ""
say "[2/4] 启动后端（8080）"
(
  cd "$SERVER_DIR" || exit 1
  SERVER__PORT="$PORT_SERVER" nohup ./mvnw spring-boot:run \
    -Dspring-boot.run.arguments=--server.port="$PORT_SERVER" \
    > "$LOG_DIR/server.log" 2>&1 &
  echo $! > "$LOG_DIR/server.pid"
) || { say "  启动失败，检查 $SERVER_DIR"; exit 1; }

say ""
say "[3/4] 启动前端（5173）"
(
  cd "$FRONT_DIR" || exit 1
  nohup npm run dev > "$LOG_DIR/front.log" 2>&1 &
  echo $! > "$LOG_DIR/front.pid"
) || { say "  启动失败，检查 $FRONT_DIR"; exit 1; }

say ""
say "[4/4] 等待服务就绪"
backend_ok=0
frontend_ok=0
wait_http "http://localhost:$PORT_SERVER/api/system/health" "后端" 150 "$LOG_DIR/server.log" && backend_ok=1

# 5173 被别的项目占用时 Vite 会顺延到 5174 / 5175，从日志里读真实端口。
# 不读的话下面会一直等 5173 等到超时，明明起来了还报「前端未就绪」。
actual_front_port="$PORT_FRONT"
i=0
while [ "$i" -lt 30 ]; do
  detected=$(sed -n 's#.*Local: *http://localhost:\([0-9][0-9]*\)/.*#\1#p' "$LOG_DIR/front.log" 2>/dev/null | head -n 1)
  if [ -n "$detected" ]; then
    actual_front_port="$detected"
    break
  fi
  sleep 1
  i=$((i + 1))
done
wait_http "http://localhost:$actual_front_port/" "前端" 60 "$LOG_DIR/front.log" && frontend_ok=1

say ""
say "----------------------------------------------"
if [ "$backend_ok" = 1 ] && [ "$frontend_ok" = 1 ]; then
  say " 全部就绪"
else
  say " 有服务未就绪，见上方日志"
fi
if [ "$actual_front_port" != "$PORT_FRONT" ]; then
  say " 注意：${PORT_FRONT} 被其他项目占用，前端已改用 ${actual_front_port}，请访问下面这个端口"
fi
say " 前端页面  http://localhost:$actual_front_port/"
say " 后端接口  http://localhost:8080/api/"
say " 接口文档  http://localhost:8080/swagger-ui.html"
say ""
say " 日志      $LOG_DIR/server.log"
say "           $LOG_DIR/front.log"
say " 停止服务  $ROOT/stop.sh"
say "----------------------------------------------"
say ""
say "服务已在本机后台运行，可以关闭这个终端窗口。"

# 在助手的沙箱终端里执行时，会话结束会连同子进程一起清理（nohup 也挡不住），
# 所以这里明确提示用户换到自己的终端窗口。
if [ -n "${CODEBUDDY_SANDBOX_BROKER_SESSION_ID:-}" ]; then
  say ""
  say "注意：检测到当前是在 AI 助手的沙箱终端里运行。"
  say "     助手会话结束后，这里启动的进程可能被一起清理。"
  say "     想长期可用，请在你自己的「终端」窗口里执行 ./dev.sh，或双击 dev.command。"
fi

exit 0
