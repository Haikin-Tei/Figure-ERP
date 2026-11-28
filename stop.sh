#!/usr/bin/env bash
#
# Figure-ERP 停止本地服务
#   用法：./stop.sh
#
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FRONT_DIR="$ROOT/front"
SERVER_DIR="$ROOT/server"

say() { printf '%s\n' "$*"; }

port_pids() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN -t 2>/dev/null || true
}

pid_cwd() {
  lsof -p "$1" 2>/dev/null | awk '$4=="cwd"{print $NF; exit}'
}

stop_project_port() {
  local port="$1" expect="$2" pid cwd found=0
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
  [ "$found" = 1 ] || say "端口 ${port} 上没有本项目的进程"
}

stop_project_port 5173 "$FRONT_DIR"
stop_project_port 8080 "$SERVER_DIR"
say "完成"
