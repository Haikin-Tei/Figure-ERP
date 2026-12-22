#!/usr/bin/env bash
# 构建某环境的发布包到 release/<env>/
#   用法：./deploy/build.sh <test|prod>
#   产物：release/<env>/figure-erp-server.jar   后端（与开发共用一套源码，只是启动 profile 不同）
#         release/<env>/web/                    前端静态资源（test / prod 的 .env 不同）
#         release/<env>/build-info.json         构建信息
#   说明：后端在 release/.build-<env>/ 临时目录里编译，不会动 server/target，
#         所以开发环境（spring-boot:run 正在用 server/target/classes）不受影响。
set -u
# shellcheck source=lib/common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib/common.sh"

ENV_NAME="$(usage_env "$(basename "$0")" "${1:-}")"
load_env "$ENV_NAME"
ensure_env_enabled "$ENV_NAME"

OUT="$RELEASE_DIR/$ENV_NAME"
TMP_BUILD="$RELEASE_DIR/.build-$ENV_NAME"
MODE="$ENV_NAME"
[ "$ENV_NAME" = "prod" ] && MODE="production"

say "==== 构建 $ENV_NAME 发布包 ===="

say "[1/3] 编译后端（Maven，临时目录构建）"
rm -rf "$TMP_BUILD"
mkdir -p "$TMP_BUILD/server"
rsync -a \
  --exclude /target \
  --exclude /config \
  --exclude /uploads \
  --exclude /docs \
  "$SERVER_DIR"/ "$TMP_BUILD/server"/

(
  cd "$TMP_BUILD/server" || exit 1
  # 优先离线构建（依赖已缓存）；失败时再联网重试一次
  if ./mvnw -o -q -DskipTests package 2>"$TMP_BUILD/mvn.err"; then
    exit 0
  fi
  echo "  （离线构建失败，尝试联网构建…）" >&2
  ./mvnw -q -DskipTests package 2>"$TMP_BUILD/mvn.err"
) || {
  tail -n 30 "$TMP_BUILD/mvn.err" >&2
  die "后端构建失败"
}

JAR="$(ls -t "$TMP_BUILD"/server/target/figure-erp-server-*.jar 2>/dev/null | head -n 1)"
[ -f "$JAR" ] || die "后端构建完成但没找到 jar 包（$TMP_BUILD/server/target）"
say "  后端 jar：$(basename "$JAR")"

say "[2/3] 构建前端（类型检查 + vite build --mode ${MODE}）"
(
  cd "$FRONT_DIR" || exit 1
  env -u NODE_OPTIONS npx vue-tsc --build || exit 1
  env -u NODE_OPTIONS npx vite build --mode "$MODE" || exit 1
) || die "前端构建失败"
[ -f "$FRONT_DIR/dist/index.html" ] || die "前端构建完成但没找到 dist/index.html"

say "[3/3] 写入发布目录 release/$ENV_NAME"
mkdir -p "$OUT"
cp "$JAR" "$OUT/figure-erp-server.jar.new" && mv "$OUT/figure-erp-server.jar.new" "$OUT/figure-erp-server.jar"
rm -rf "$OUT/web.new" "$OUT/web.old"
cp -R "$FRONT_DIR/dist" "$OUT/web.new"
if [ -d "$OUT/web" ]; then
  mv "$OUT/web" "$OUT/web.old"
fi
mv "$OUT/web.new" "$OUT/web"
rm -rf "$OUT/web.old"

cat > "$OUT/build-info.json" <<JSON
{
  "env": "$ENV_NAME",
  "buildTime": "$(date '+%Y-%m-%d %H:%M:%S')",
  "gitCommit": "$(git -C "$ROOT_DIR" rev-parse --short HEAD 2>/dev/null || echo unknown)",
  "frontMode": "$MODE",
  "jarBytes": $(wc -c < "$OUT/figure-erp-server.jar" | tr -d ' ')
}
JSON

rm -rf "$TMP_BUILD"
say "  后端：release/$ENV_NAME/figure-erp-server.jar"
say "  前端：release/$ENV_NAME/web/"
say "构建完成"
