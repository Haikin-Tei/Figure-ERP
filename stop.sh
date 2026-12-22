#!/usr/bin/env bash
#
# Figure-ERP 停止本地服务
#   用法：./stop.sh
#
# 为什么前端要扫一段端口：5173 被别的项目占用时 Vite 会顺延到 5174 / 5175，
# 这些进程同样属于本项目，只清 5173 会让它们一直占着端口，下次启动就「端口被占、
# 页面白屏、请求不响应」。另外 Vite 事件循环卡死后会忽略 SIGTERM，必须补 SIGKILL。
#
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FRONT_DIR="$ROOT/front"
SERVER_DIR="$ROOT/server"
PORT_SERVER=8080

say() { printf '%s\n' "$*"; }

port_pids() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN -t 2>/dev/null || true
}

pid_cwd() {
  lsof -p "$1" 2>/dev/null | awk '$4=="cwd"{print $NF; exit}'
}

# 只停「工作目录属于本项目」的进程，避免误杀同样占用 5173 的其他项目
stop_project_port() {
  local port="$1" expect="$2" quiet="${3:-}" pid cwd found=0 i=0
  for pid in $(port_pids "$port"); do
    cwd="$(pid_cwd "$pid")"
    case "$cwd" in
      "$expect"|"$expect"/*)
        say "停止 PID=${pid}（端口 ${port}，${expect}）"
        kill "$pid" 2>/dev/null || true
        found=1
        ;;
      *)
        say "跳过 PID=${pid}（端口 ${port}，属于其他项目：${cwd:-未知}）"
        ;;
    esac
  done

  if [ "$found" = 0 ]; then
    [ -n "$quiet" ] || say "端口 ${port} 上没有本项目的进程"
    return 0
  fi

  # 等 5 秒；卡死的进程不响应 SIGTERM，补一刀 -9
  while [ "$i" -lt 5 ] && [ -n "$(port_pids "$port")" ]; do
    sleep 1
    i=$((i + 1))
  done
  if [ -n "$(port_pids "$port")" ]; then
    for pid in $(port_pids "$port"); do
      cwd="$(pid_cwd "$pid")"
      case "$cwd" in
        "$expect"|"$expect"/*)
          say "PID=${pid} 未响应 SIGTERM，强制结束"
          kill -9 "$pid" 2>/dev/null || true
          ;;
      esac
    done
  fi
}

# 前端：5173 起顺延的端口都要查，常见的 5173~5175
for p in 5173 5174 5175 5176; do
  stop_project_port "$p" "$FRONT_DIR" quiet
done
stop_project_port "$PORT_SERVER" "$SERVER_DIR"
say "完成"
