#!/usr/bin/env bash
# 初始化某环境的数据库（首次）或检查是否已存在
#   用法：./deploy/init-db.sh <test|prod> [--reset]
#   --reset 仅测试环境可用：DROP 后重建（清空测试数据），生产环境禁止
set -u
# shellcheck source=lib/common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib/common.sh"

ENV_NAME="$(usage_env "$(basename "$0")" "${1:-}")"
RESET=0
shift || true
for arg in "$@"; do
  case "$arg" in
    --reset) RESET=1 ;;
    *) die "未知参数：${arg}（支持 --reset）" ;;
  esac
done

load_env "$ENV_NAME"
ensure_env_enabled "$ENV_NAME"

if [ "$RESET" = 1 ] && [ "$ENV_NAME" = "prod" ]; then
  die "生产环境禁止 --reset（会清空全部数据）"
fi

SCHEMA="$SERVER_DIR/db/schema.sql"
[ -f "$SCHEMA" ] || die "找不到建表脚本 $SCHEMA"

mysql_exec() {
  MYSQL_PWD="${DB_PASSWORD:-}" mysql -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USERNAME" --default-character-set=utf8mb4 "$@"
}

mysql_exec -N -B -e "SELECT 1" >/dev/null 2>&1 \
  || die "连不上 MySQL（$DB_USERNAME@$DB_HOST:${DB_PORT}），请确认 MySQL 已启动、deploy/env/$ENV_NAME.env 的账号密码正确"

if [ "$RESET" = 1 ]; then
  say "  重建数据库 ${DB_NAME}（DROP + CREATE，仅测试环境）"
  mysql_exec -e "DROP DATABASE IF EXISTS \`$DB_NAME\`; CREATE DATABASE \`$DB_NAME\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;" \
    || die "重建数据库 $DB_NAME 失败"
fi

DB_EXISTS="$(mysql_exec -N -B -e "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='$DB_NAME'")"
TABLE_COUNT=0
if [ "$DB_EXISTS" = "1" ]; then
  TABLE_COUNT="$(mysql_exec -N -B -e "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='$DB_NAME'")"
fi

if [ "$DB_EXISTS" != "1" ] || [ "$TABLE_COUNT" = "0" ]; then
  say "  初始化数据库 ${DB_NAME}（导入 server/db/schema.sql）"
  # schema.sql 头部固定写的是 figure_erp，这里替换成当前环境的库名再导入
  sed "s/\`figure_erp\`/\`$DB_NAME\`/g" "$SCHEMA" | mysql_exec || die "导入 schema.sql 失败"
  TABLE_COUNT="$(mysql_exec -N -B -e "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='$DB_NAME'")"
  say "  数据库 $DB_NAME 初始化完成（$TABLE_COUNT 张表）"
else
  say "  数据库 $DB_NAME 已存在（$TABLE_COUNT 张表），跳过建表"
  say "  提示：若本次发布包含表结构变更，请把 server/db/schema.sql 末尾的增量 SQL 执行到 $DB_NAME"
fi
