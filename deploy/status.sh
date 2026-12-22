#!/usr/bin/env bash
# 查看 dev / test / prod 三套环境的运行状态
#   用法：./deploy/status.sh
set -u
# shellcheck source=lib/common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib/common.sh"

http_body() { curl -fsS --max-time 3 "$1" 2>/dev/null || true; }
json_field() { printf '%s' "$1" | sed -n "s/.*\"$2\":\"\\([^\"]*\\)\".*/\\1/p"; }
pid_of() { [ -f "$1" ] && cat "$1" 2>/dev/null || true; }

say "=============================================="
say " Figure-ERP 环境状态"
say "=============================================="

say ""
say "[dev 开发环境] 前端 http://localhost:5173/  后端 http://localhost:8080/api/  库 figure_erp"
DEV_HEALTH="$(http_body http://127.0.0.1:8080/api/system/health)"
if [ -n "$DEV_HEALTH" ]; then
  say "  后端：运行中（$(json_field "$DEV_HEALTH" status)）"
else
  say "  后端：未运行"
fi
if curl -fsS -o /dev/null --max-time 3 http://127.0.0.1:5173/ 2>/dev/null; then
  say "  前端：运行中"
else
  say "  前端：未运行"
fi

for e in test prod; do
  say ""
  if [ ! -f "$(env_file "$e")" ]; then
    say "[$e 环境] 未配置（缺少 deploy/env/$e.env，可复制 $e.env.example 后填写）"
    continue
  fi
  load_env "$e"
  if [ "${ENV_ENABLED:-1}" = "0" ]; then
    say "[$e 环境] 已关闭（ENV_ENABLED=0，端口 ${WEB_PORT} / ${APP_PORT} 未启用；库 $DB_NAME 与 release/$e 发布包保留）"
    say "  重新启用：把 deploy/env/$e.env 的 ENV_ENABLED 改为 1，再执行 ./deploy/deploy.sh $e"
    continue
  fi
  say "[$e 环境] 前端 http://localhost:$WEB_PORT/  后端 http://127.0.0.1:$APP_PORT/api/  库 $DB_NAME"
  HEALTH="$(http_body "http://127.0.0.1:$APP_PORT/api/system/health")"
  if [ -n "$HEALTH" ]; then
    say "  后端：运行中（PID $(pid_of "$SERVER_PID_FILE")，$(json_field "$HEALTH" status)，env=$(json_field "$HEALTH" env)）"
  else
    say "  后端：未运行"
  fi
  if curl -fsS -o /dev/null --max-time 3 "http://127.0.0.1:$WEB_PORT/healthz" 2>/dev/null; then
    say "  前端：运行中（PID $(pid_of "$WEB_PID_FILE")）"
  else
    say "  前端：未运行"
  fi
  if [ -f "$RELEASE_DIR/$e/build-info.json" ]; then
    say "  发布包：$(tr -d '\n' < "$RELEASE_DIR/$e/build-info.json" | sed 's/  */ /g')"
  else
    say "  发布包：未构建（执行 ./deploy/build.sh ${e}）"
  fi
done
