#!/usr/bin/env bash
# 一键发布到指定环境：停止旧服务 → 构建 → 初始化/检查数据库 → 启动 → 冒烟检查
#   用法：./deploy/deploy.sh <test|prod> [--skip-build] [--reset-db]
#     --skip-build  复用 release/<env> 现有产物，只重启
#     --reset-db    重建数据库（仅测试环境，会清空测试数据）
set -u
# shellcheck source=lib/common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib/common.sh"

ENV_NAME="$(usage_env "$(basename "$0")" "${1:-}")"
shift || true

SKIP_BUILD=0
RESET_DB=0
while [ $# -gt 0 ]; do
  case "$1" in
    --skip-build) SKIP_BUILD=1 ;;
    --reset-db) RESET_DB=1 ;;
    *) die "未知参数：$1（支持 --skip-build / --reset-db）" ;;
  esac
  shift
done

load_env "$ENV_NAME"
ensure_env_enabled "$ENV_NAME"

say "=============================================="
say " Figure-ERP 发布到 ${ENV_NAME} 环境"
say " 前端入口 http://localhost:$WEB_PORT/"
say " 后端端口 ${APP_PORT}，数据库 $DB_NAME"
say "=============================================="

say ""
say "[1/5] 停止旧服务"
stop_env "$ENV_NAME"

say ""
say "[2/5] 构建发布包"
if [ "$SKIP_BUILD" = 1 ]; then
  say "  跳过构建（--skip-build），使用 release/$ENV_NAME 现有产物"
else
  "$DEPLOY_DIR/build.sh" "$ENV_NAME" || die "构建失败，旧服务已停止；修复后重新执行 ./deploy/deploy.sh $ENV_NAME"
fi

say ""
say "[3/5] 初始化 / 检查数据库"
if [ "$RESET_DB" = 1 ]; then
  "$DEPLOY_DIR/init-db.sh" "$ENV_NAME" --reset || die "数据库初始化失败"
else
  "$DEPLOY_DIR/init-db.sh" "$ENV_NAME" || die "数据库初始化失败"
fi

say ""
say "[4/5] 启动服务"
start_env "$ENV_NAME" || die "服务启动失败，查看日志：$LOG_DIR/$ENV_NAME/"

say ""
say "[5/5] 发布后冒烟检查"
node "$DEPLOY_DIR/smoke.cjs" "$ENV_NAME" || die "冒烟检查未通过，查看日志：$LOG_DIR/$ENV_NAME/"

say ""
say "----------------------------------------------"
say " 发布完成：$ENV_NAME 环境已就绪"
say " 前端页面  http://localhost:$WEB_PORT/"
say " 后端接口  http://127.0.0.1:$APP_PORT/api/"
say " 日志目录  $LOG_DIR/$ENV_NAME/"
say " 查看状态  ./deploy/status.sh"
say "----------------------------------------------"

if [ -n "${CODEBUDDY_SANDBOX_BROKER_SESSION_ID:-}" ]; then
  say ""
  say "注意：检测到当前是在 AI 助手的沙箱终端里运行，会话结束后进程可能被一起清理。"
  say "     想长期可用，请在你自己的「终端」窗口里执行 ./deploy/start.sh $ENV_NAME"
fi
