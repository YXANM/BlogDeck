#!/data/data/com.termux/files/usr/bin/bash
# BlogDeck · 手机端构建
#
# 用法：
#   bash /storage/emulated/0/BlogDeck/build.sh            正常构建（safe 档）
#   bash /storage/emulated/0/BlogDeck/build.sh --reinstall  强制重装依赖
#   BLOGDECK_TIER=native bash .../build.sh                完整流水线（sharp + pagefind）
#
# 档位（APP 设置页可切，会以 BLOGDECK_TIER 传进来）：
#   safe   passthrough 图片 + 跳过 pagefind —— 真机验证过的唯一档位
#   native sharp + pagefind 全跑 —— 未在真机验证，失败时回切 safe
#   其它值 一律按 safe 处理，避免把拼错的档位当新特性
#
# 目录约定：
#   真源      /storage/emulated/0/BlogDeck/myblog   （APP 编辑、git 收在共享存储）
#   工作区    ~/BlogDeck/build                      （ext4，符号链接正常，node_modules 常驻）
#   日志      /storage/emulated/0/BlogDeck/logs
#   产物回写  真源/dist                             （给 APP 的 WebView 预览）

set -uo pipefail

# 30 分钟硬超时：脚本自己再包一层 timeout，APP 直接调用也能生效。
# 用环境变量防递归；找不到 timeout 时照常跑，不让「少装一个包」把构建整个拦死。
if [ "${BLOGDECK_TIMEOUT_WRAPPED:-0}" != "1" ]; then
  if command -v timeout >/dev/null 2>&1; then
    export BLOGDECK_TIMEOUT_WRAPPED=1
    exec timeout -k 10 "${BLOGDECK_TIMEOUT:-1800}" bash "$0" "$@"
  else
    echo "⚠ 未找到 timeout，本次构建不会自动超时" >&2
  fi
fi

SRC=${BLOGDECK_SRC:-/storage/emulated/0/BlogDeck/myblog}
WORK=${BLOGDECK_WORK:-$HOME/BlogDeck/build}
LOGS=${BLOGDECK_LOGS:-/storage/emulated/0/BlogDeck/logs}
TIER=${BLOGDECK_TIER:-safe}
LOCK=$HOME/BlogDeck/.build.lock
MAX_LOG_BYTES=204800
FORCE_INSTALL=0
[ "${1:-}" = "--reinstall" ] && FORCE_INSTALL=1

case "$TIER" in
  safe|native) ;;
  *) TIER=safe ;;
esac

LOG=$LOGS/build.log

mkdir -p "$WORK" "$LOGS" "$HOME/BlogDeck" || { echo "无法创建目录"; exit 1; }

# 日志按大小轮转：build.log 写满 200KB 就挪到 .1，旧 .1 挪到 .2，只留 3 份
rotate_logs() {
  [ -f "$LOG" ] || return 0
  size=$(wc -c < "$LOG" 2>/dev/null || echo 0)
  [ "$size" -ge "$MAX_LOG_BYTES" ] || return 0
  rm -f "$LOG.2"
  [ -f "$LOG.1" ] && mv "$LOG.1" "$LOG.2"
  mv "$LOG" "$LOG.1"
}
rotate_logs

ts()  { date '+%H:%M:%S'; }
log() { printf '[%s] %s\n' "$(ts)" "$*" | tee -a "$LOG"; }
hr()  { printf '\n%s\n' "$*" | tee -a "$LOG"; }
# die <消息> [退出码]：退出码要原样带出去，APP 靠 __BLOGDECK_EXIT__<code> 区分失败类别
die() { die_msg=$1; die_code=${2:-1}; log "✗ $die_msg"; log "日志：$LOG"; exit "$die_code"; }

exec 3>&1
hr "BlogDeck 构建开始  $(date '+%Y-%m-%d %H:%M:%S')"
log "真源   $SRC"
log "工作区 $WORK"
log "日志   $LOG"
log "档位   $TIER"

# ---------- 0. 前置检查 ----------
hr "0/5 前置检查"
for c in node pnpm rsync; do
  command -v "$c" >/dev/null 2>&1 || die "缺少 $c（rsync 用 pkg install rsync 安装）"
done

# RUN_COMMAND 起的环境没有 termux-exec，内核看到 pnpm 的
# #!/usr/bin/env node 会觉得 /usr/bin/env 不存在，直接报 bad interpreter。
# 所以约定：pnpm 一律用 node 显式拉起，不依赖 shebang。
PNPM_REAL=$(readlink -f "$(command -v pnpm)" 2>/dev/null || command -v pnpm)
pnpm_run() {
  case "$PNPM_REAL" in
    *.js|*.cjs|*.mjs) node "$PNPM_REAL" "$@" ;;
    *) "$PNPM_REAL" "$@" ;;
  esac
}

log "node $(node -v) · pnpm $(pnpm_run -v 2>&1 | tail -1)"
[ -f "$SRC/package.json" ] || die "真源里没有 package.json，仓库还没就位"

# 单实例锁：构建期间重复触发直接退出
if ! mkdir "$LOCK" 2>/dev/null; then
  die "已有构建在进行（锁 $LOCK）；确认没有进程后手动删除该目录"
fi
trap 'rmdir "$LOCK" 2>/dev/null' EXIT
# timeout 发 TERM 时先把锁清掉再退，别把下一轮构建挡在门外
trap 'exit 124' TERM
trap 'exit 130' INT

# 构建期间不让系统睡过去
command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock && log "已持有唤醒锁"

# ---------- 1. 同步真源 → 工作区 ----------
hr "1/5 同步源码"
# node_modules / dist / .astro / .git 不同步：前三个由工作区自己管，.git 只在真源里操作
if ! rsync -a --delete \
      --exclude node_modules --exclude dist --exclude .astro --exclude .git \
      --exclude '*.log' \
      "$SRC"/ "$WORK"/ 2>&1 | tee -a "$LOG"; then
  die "同步失败"
fi
log "同步完成（$(find "$WORK" -name '*.md' -path '*content*' | wc -l) 篇 Markdown）"

# 真源 .npmrc 写着 manage-package-manager-versions = true，pnpm 会去下载
# packageManager 指定的 @pnpm/exe@9.14.4，而它没有 android-arm64 二进制，必然报
# ERR_PNPM_PNPM_ENGINE_NO_NATIVE_BINARY。只在工作区副本里关掉，真源保持与桌面端/CI 一致。
if [ -f "$WORK/.npmrc" ]; then
  sed -i 's/^[[:space:]]*manage-package-manager-versions.*/manage-package-manager-versions = false/' "$WORK/.npmrc"
else
  printf 'manage-package-manager-versions = false\n' > "$WORK/.npmrc"
fi
log "已关闭 pnpm 自动版本切换（工作区副本）"

# ---------- 2. 安装依赖 ----------
hr "2/5 依赖"
need_install=0
[ "$FORCE_INSTALL" = 1 ] && need_install=1
[ -d "$WORK/node_modules/.pnpm" ] || need_install=1

if [ "$need_install" = 1 ]; then
  log "执行 pnpm install --ignore-scripts（跳过 sharp / pagefind 的安装脚本）"
  t0=$(date +%s)
  # --ignore-scripts：不跑 preinstall(only-allow) 与 sharp、pagefind 的 postinstall
  # 不加 --frozen-lockfile：pnpm 12 可能想升级旧 lockfile，出现在工作区副本里无所谓
  # 必须在工作区里执行：pnpm 认的是「当前目录的 package.json」
  if ! ( cd "$WORK" && pnpm_run install --ignore-scripts --prefer-offline --no-frozen-lockfile ) 2>&1 \
        | tee -a "$LOG" | tail -20; then
    log "pnpm 输出已截断，完整内容见日志"
    grep -iE 'ERR_|error' "$LOG" | tail -5 | sed 's/^/    /'
  fi
  [ -d "$WORK/node_modules/.pnpm" ] || die "依赖安装失败，看日志里的 ERROR 行"
  log "安装耗时 $(( $(date +%s) - t0 ))s"
else
  log "复用已有 node_modules（要重装加 --reinstall）"
fi

# ---------- 3. 构建 ----------
if [ "$TIER" = "native" ]; then
  hr "3/5 astro build（native 档：sharp 转换图片 + 本机 pagefind）"
else
  hr "3/5 astro build（safe 档：passthrough 图片 + 跳过 pagefind）"
fi
t0=$(date +%s)
build_rc=0
(
  cd "$WORK" || exit 1
  if [ "$TIER" = "safe" ]; then
    export BLOGDECK_PASSTHROUGH_IMAGES=1
  fi
  node scripts/encrypt-posts.js || exit 2
  npx --no-install astro build || exit 3
  if [ "$TIER" = "native" ]; then
    npx --no-install pagefind --site dist || exit 4
  fi
) 2>&1 | tee -a "$LOG" | tail -40
build_rc=${PIPESTATUS[0]}
if [ "$build_rc" != 0 ]; then
  die "构建失败，退出码 $build_rc（1=目录问题 2=加密脚本 3=astro build 4=pagefind；native 档失败请回切 safe）" "$build_rc"
fi
log "构建耗时 $(( $(date +%s) - t0 ))s（$TIER 档）"

if [ "$TIER" = "native" ]; then
  [ -d "$WORK/dist/pagefind" ] || die "native 档要求 dist/pagefind，但索引没生成" 4
  log "搜索索引已生成：$(find "$WORK/dist/pagefind" -type f | wc -l) 个文件"
fi

[ -f "$WORK/dist/index.html" ] || die "dist/index.html 不存在，构建产物异常"

# ---------- 3.5 密文回写真源 ----------
# encrypt-posts.js 只在工作区里生成 / 清理 posts 下的密文，工作区不会同步回真源。
# 但 CI（Cloudflare）上没有 private-src，只能靠仓库里已提交的密文构建，
# 所以密文必须落进真源才能被提交。这里只搬带 <!-- ENCRYPTED --> 标记的文件，
# 普通文章不碰；工作区里已被清理的旧密文，同步从真源删掉。
POSTS_SRC="$SRC/src/content/posts"
POSTS_WORK="$WORK/src/content/posts"
enc_new=0
enc_del=0
if [ -d "$POSTS_WORK" ]; then
  for f in "$POSTS_WORK"/*.md; do
    [ -f "$f" ] || continue
    grep -q '<!-- ENCRYPTED' "$f" 2>/dev/null || continue
    b=$(basename "$f")
    if [ -f "$POSTS_SRC/$b" ] && [ "$(cat "$f")" = "$(cat "$POSTS_SRC/$b")" ]; then
      continue
    fi
    cp -f "$f" "$POSTS_SRC/$b" && enc_new=$((enc_new+1))
  done
  for f in "$POSTS_SRC"/*.md; do
    [ -f "$f" ] || continue
    grep -q '<!-- ENCRYPTED' "$f" 2>/dev/null || continue
    if [ ! -f "$POSTS_WORK/$(basename "$f")" ]; then
      rm -f "$f" && enc_del=$((enc_del+1))
    fi
  done
  log "密文回写：新增/更新 $enc_new 个，清理 $enc_del 个（src/content/posts）"
fi

# ---------- 4. 产物回写 ----------
hr "4/5 回写 dist"
rsync -a --delete "$WORK/dist/" "$SRC/dist/" 2>&1 | tee -a "$LOG"
pages=$(find "$SRC/dist" -name '*.html' | wc -l)
log "dist 已回写：$pages 个 HTML，$(du -sh "$SRC/dist" | cut -f1)"

# ---------- 5. 收尾 ----------
hr "5/5 收尾"
command -v termux-wake-unlock >/dev/null 2>&1 && termux-wake-unlock

hr "构建成功  $(date '+%Y-%m-%d %H:%M:%S')"
log "✓ 产物：$SRC/dist"
log "✓ 日志：$LOG"
exit 0