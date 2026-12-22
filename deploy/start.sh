#!/usr/bin/env bash
# 启动指定环境（不重新构建，使用 release/<env> 现有产物）
#   用法：./deploy/start.sh <test|prod>
set -u
# shellcheck source=lib/common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib/common.sh"

ENV_NAME="$(usage_env "$(basename "$0")" "${1:-}")"
load_env "$ENV_NAME"
ensure_env_enabled "$ENV_NAME"

say "==== 启动 $ENV_NAME 环境 ===="
stop_env "$ENV_NAME"
start_env "$ENV_NAME" || die "启动失败，查看日志：$LOG_DIR/$ENV_NAME/"

say ""
say " 前端页面  http://localhost:$WEB_PORT/"
say " 后端接口  http://127.0.0.1:$APP_PORT/api/"
say " 数据库    $DB_NAME"
say " 日志目录  $LOG_DIR/$ENV_NAME/"
