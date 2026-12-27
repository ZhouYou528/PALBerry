#!/bin/bash
set -eu
cd "$(dirname "$0")"
echo 'BlackBerry 9900 · PALBerry'
echo '请连接同一个可信的家庭 Wi-Fi。此工具通过未加密的局域网 HTTP 发送文件。'
echo '可选择你自己的 DOS 资源 ZIP 一并传输。点“取消”只提供安装程序。'
zipfile="$(/usr/bin/osascript -e 'POSIX path of (choose file with prompt "选择要传到手机的 DOS 资源 ZIP。取消则只传程序。")' 2>/dev/null || true)"
if [ -n "$zipfile" ]; then
  exec python3 serve.py --data "$zipfile"
fi
exec python3 serve.py
