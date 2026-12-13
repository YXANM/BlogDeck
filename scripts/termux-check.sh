#!/data/data/com.termux/files/usr/bin/bash
# BlogDeck · Termux 环境自检
# 用法： bash /storage/emulated/0/BlogDeck/check.sh
# 只读检查，不安装、不修改任何配置。

SB=/storage/emulated/0/BlogDeck
pass=0
fail=0
warn=0

ok()   { printf '  \033[32m[ OK ]\033[0m %s\n' "$1"; pass=$((pass+1)); }
bad()  { printf '  \033[31m[FAIL]\033[0m %s\n' "$1"; fail=$((fail+1)); }
meh()  { printf '  \033[33m[WARN]\033[0m %s\n' "$1"; warn=$((warn+1)); }
head_() { printf '\n\033[1m%s\033[0m\n' "$1"; }

printf '\nBlogDeck · Termux 环境自检\n'
printf '时间 %s\n' "$(date '+%Y-%m-%d %H:%M:%S')"

# ---------- 1. 基础包 ----------
head_ '1. 基础包'
for c in node git pnpm termux-wake-lock; do
  if command -v "$c" >/dev/null 2>&1; then ok "$c 已安装：$(command -v "$c")"; else bad "$c 缺失"; fi
done
[ -x "$PREFIX/bin/pkg" ] && ok "pkg 可用" || bad "pkg 不可用"

# ---------- 2. 运行时 ----------
head_ '2. Node 运行时'
if command -v node >/dev/null 2>&1; then
  nv=$(node -v 2>/dev/null)
  major=$(node -p 'process.versions.node.split(".")[0]' 2>/dev/null)
  arch=$(node -p 'process.arch' 2>/dev/null)
  printf '  node %s  arch=%s  prefix=%s\n' "$nv" "$arch" "$(dirname "$(dirname "$(command -v node)")")"
  if [ "${major:-0}" -ge 20 ] 2>/dev/null; then ok "Node 版本满足 Astro 要求（>=20）"; else bad "Node 版本过低：$nv"; fi
  [ "$arch" = "arm64" ] && ok "架构 arm64（原生 bionic）" || meh "架构为 $arch，不是预期的 arm64"
  case "$(command -v node)" in
    "$PREFIX"/*) ok "Node 来自 Termux 前缀，不是 proot/其他发行版" ;;
    *) warn_path="$(command -v node)"; meh "Node 不在 \$PREFIX 下：$warn_path" ;;
  esac
fi
if command -v pnpm >/dev/null 2>&1; then
  ok "pnpm $(pnpm -v 2>/dev/null)"
  printf '  registry = %s\n' "$(pnpm config get registry 2>/dev/null)"
fi

# ---------- 3. 存储权限与目录 ----------
head_ '3. 存储权限与目录'
if ls /storage/emulated/0 >/dev/null 2>&1; then
  ok "外部存储可读（termux-setup-storage 已生效）"
else
  bad "无法读取 /storage/emulated/0 —— 重跑 termux-setup-storage 并点允许"
fi
for d in "$SB" "$SB/myblog" "$SB/logs"; do
  if [ -d "$d" ]; then
    if [ -w "$d" ]; then ok "目录存在且可写：$d"; else bad "目录存在但不可写：$d"; fi
  else
    bad "目录缺失：$d"
  fi
done
printf '  剩余空间：%s\n' "$(df -h /storage/emulated/0 2>/dev/null | awk 'NR==2{print $4" 可用 / "$2}')"

# ---------- 4. Termux 配置 ----------
head_ '4. Termux 配置'
TP="$HOME/.termux/termux.properties"
if [ -f "$TP" ]; then
  cnt=$(grep -c '^[[:space:]]*allow-external-apps[[:space:]]*=[[:space:]]*true' "$TP" 2>/dev/null)
  case "$cnt" in
    1) ok "allow-external-apps = true（1 处）" ;;
    0) bad "allow-external-apps 未开启，外部 APP 无法调用 Termux" ;;
    *) meh "allow-external-apps 重复写了 $cnt 次（不致命，建议合并成一行）" ;;
  esac
else
  bad "缺少 $TP —— 先启动一次 Termux 主界面再配置"
fi

# ---------- 5. 网络 ----------
head_ '5. 网络'
if command -v node >/dev/null 2>&1; then
  code=$(node -e 'fetch("https://registry.npmjs.org/pnpm",{signal:AbortSignal.timeout(15000)}).then(r=>console.log(r.status)).catch(()=>console.log("ERR"))' 2>/dev/null)
  if [ "$code" = "200" ]; then ok "npm registry 可达（HTTP 200）"; else bad "npm registry 不可达：$code"; fi
  code2=$(node -e 'fetch("https://github.com",{signal:AbortSignal.timeout(15000)}).then(r=>console.log(r.status)).catch(()=>console.log("ERR"))' 2>/dev/null)
  if [ "$code2" = "200" ]; then ok "github.com 可达（HTTP 200）"; else meh "github.com 不可达：$code2（推送可能失败）"; fi
fi

# ---------- 6. 文件系统能力探测 ----------
head_ '6. 文件系统能力（决定构建目录怎么放）'
cd "$HOME" || exit 1
if ln -s .probe-target .probe-link 2>/dev/null; then ok "私有目录支持符号链接"; rm -f .probe-link; else bad "私有目录不支持符号链接（异常）"; fi

if ln -s .probe-target "$SB/.probe-link" 2>/dev/null; then
  meh "共享存储支持符号链接（与预期不同，构建目录可放宽）"; rm -f "$SB/.probe-link"
else
  meh "共享存储不支持符号链接（已知限制）—— node_modules 只放私有目录"
fi

printf '#!/bin/sh\necho probe-ok\n' > "$SB/.probe.sh" 2>/dev/null
if [ -s "$SB/.probe.sh" ]; then
  if "$SB/.probe.sh" >/dev/null 2>&1; then
    meh "共享存储可执行脚本（noexec 未生效）"
  else
    meh "共享存储不可执行脚本（已知限制）—— 脚本一律用 bash <路径> 方式运行"
  fi
  rm -f "$SB/.probe.sh"
else
  bad "无法在共享存储写文件"
fi

# ---------- 汇总 ----------
head_ '汇总'
printf '  通过 %d  警告 %d  失败 %d\n' "$pass" "$warn" "$fail"
if [ "$fail" -eq 0 ]; then
  printf '  \033[32m环境就绪\033[0m —— 可以进入 S2（手机端真跑构建）\n'
  printf '  构建目录策略：真源 %s/myblog ｜ 构建工作区 ~/BlogDeck/build\n\n' "$SB"
  exit 0
else
  printf '  \033[31m存在 %d 项失败\033[0m —— 按上面的 [FAIL] 逐条处理后重跑\n\n' "$fail"
  exit 1
fi