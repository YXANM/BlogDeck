#!/data/data/com.termux/files/usr/bin/bash
# BlogDeck · 真机预览（astro dev）
#
# 与 build.sh 共用真源 / 工作区：先把 myblog 同步到 ~/BlogDeck/build，
# 再在 127.0.0.1:4321 起 astro dev。APP 的 WebView 直接连这个地址，
# 看到的就是站点真实路由与样式，而不是离线近似渲染。
#
# 生命周期：脚本 exec 成 node 后一直前台跑；APP 关闭预览时发一条
# pkill -f "astro dev.*--port 4321" 把它收掉。构建进行中拒绝启动，
# 避免 rsync --delete 把正在构建的工作区搅乱。

set -u

SRC=${BLOGDECK_SRC:-/storage/emulated/0/BlogDeck/myblog}
WORK=${BLOGDECK_WORK:-$HOME/BlogDeck/build}
LOGS=${BLOGDECK_LOGS:-/storage/emulated/0/BlogDeck/logs}
PORT=${BLOGDECK_PREVIEW_PORT:-4321}
LOCK=$HOME/BlogDeck/.build.lock
PIDFILE=$LOGS/preview.pid
LOG=$LOGS/preview.log

mkdir -p "$WORK" "$LOGS" "$HOME/BlogDeck" || { echo "✗ 无法创建目录"; exit 1; }

if [ -d "$LOCK" ]; then
  echo "✗ 构建正在进行（$LOCK），等构建结束再开真机预览"
  exit 2
fi

# 收掉上一轮 dev server：先按 pid，再按命令行兜底（pid 文件可能被清掉）
if [ -f "$PIDFILE" ]; then
  kill "$(cat "$PIDFILE")" 2>/dev/null || true
  rm -f "$PIDFILE"
fi
pkill -f "astro dev.*--port $PORT" 2>/dev/null || true
sleep 0.3

if ! rsync -a --delete \
      --exclude node_modules --exclude dist --exclude .astro --exclude .git \
      --exclude '*.log' \
      "$SRC"/ "$WORK"/; then
  echo "✗ 同步到工作区失败"
  exit 1
fi

cd "$WORK" || exit 1

# pnpm 的 shebang 在 RUN_COMMAND 环境里会 bad interpreter，统一用 node 显式拉起
pnpm_run() {
  local real
  real=$(readlink -f "$(command -v pnpm)" 2>/dev/null || command -v pnpm)
  case "$real" in
    *.js|*.cjs|*.mjs) node "$real" "$@" ;;
    *) "$real" "$@" ;;
  esac
}

if [ ! -d node_modules ]; then
  echo "首次预览：安装依赖（--ignore-scripts，跳过 sharp / pagefind）"
  pnpm_run install --ignore-scripts --prefer-offline --no-frozen-lockfile || exit 1
fi

echo "启动 astro dev：http://127.0.0.1:$PORT"
echo "日志：$LOG"
exec env BLOGDECK_PASSTHROUGH_IMAGES=1 npx astro dev --host 127.0.0.1 --port "$PORT" > "$LOG" 2>&1
