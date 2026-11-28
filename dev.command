#!/usr/bin/env bash
# 双击即可启动 Figure-ERP（macOS 会用「终端」执行本文件）
# 真正的启动逻辑在 dev.sh，这里只负责转过去，并在结束后停住窗口方便看结果。
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

"$DIR/dev.sh"
status=$?

echo ""
if [ "$status" -eq 0 ]; then
  printf '按回车键关闭此窗口（服务会继续在后台运行）...'
else
  printf '启动失败（退出码 %s），按回车键关闭...' "$status"
fi
read -r _
