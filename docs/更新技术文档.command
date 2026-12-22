#!/bin/bash
# 双击本文件：根据当前数据库表结构 + 接口契约，重新生成《项目技术详情》并在浏览器打开。
# 生成器：server/docs/tools/gen-tech-doc.py
# 若数据库没启动导致生成失败，会退回打开上一次生成的版本，不影响查阅。

DIR="$(cd "$(dirname "$0")" && pwd)"
DOC="$DIR/项目技术详情.html"
cd "$DIR/.." || exit 1

PY=/usr/bin/python3
[ -x "$PY" ] || PY="$(command -v python3)"
if [ -z "$PY" ]; then
  echo "没找到 python3，无法生成文档。"
  read -r -p "按回车关闭…" _
  exit 1
fi

echo "=============================================="
echo " 正在更新《Figure-ERP 项目技术详情》"
echo "=============================================="
echo ""

if "$PY" server/docs/tools/gen-tech-doc.py; then
  echo ""
  echo "✓ 已按当前数据库结构重新生成。"
else
  echo ""
  echo "✗ 生成失败（多半是 MySQL 没启动）。"
  echo "  先执行 ./dev.sh 启动服务后再试；本次将打开上一次生成的版本。"
fi

echo ""
open "$DOC"
echo "已在浏览器打开：docs/项目技术详情.html"
echo ""
printf '按回车键关闭此窗口…'
read -r _
