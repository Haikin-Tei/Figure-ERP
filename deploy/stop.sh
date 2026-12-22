#!/usr/bin/env bash
# 停止指定环境（或 test + prod 全部）
#   用法：./deploy/stop.sh <test|prod|all>
#   开发环境（8080 / 5173）请用根目录的 ./stop.sh
set -u
# shellcheck source=lib/common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib/common.sh"

TARGET="${1:-}"
if [ "$TARGET" = "all" ]; then
  for e in test prod; do
    [ -f "$(env_file "$e")" ] || continue
    say "==== 停止 $e 环境 ===="
    stop_env "$e"
  done
  say "完成（开发环境请用根目录 ./stop.sh 停止）"
  exit 0
fi

ENV_NAME="$(usage_env "$(basename "$0")" "$TARGET")"
say "==== 停止 $ENV_NAME 环境 ===="
stop_env "$ENV_NAME"
say "完成"
