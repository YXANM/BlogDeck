#!/data/data/com.termux/files/usr/bin/bash
# BlogDeck · GitHub 连通性诊断
# 用法： bash /storage/emulated/0/BlogDeck/probe-github.sh
# 只做网络探测，不改任何配置、不 clone 任何东西。

node_ok=0
command -v node >/dev/null 2>&1 && node_ok=1

hr() { printf '\n\033[1m%s\033[0m\n' "$1"; }

printf '\nBlogDeck · GitHub 连通性诊断\n时间 %s\n' "$(date '+%Y-%m-%d %H:%M:%S')"

hr '1. DNS 解析'
if [ "$node_ok" = 1 ]; then
  node -e '
const dns=require("dns");
const hosts=["github.com","api.github.com","codeload.github.com","raw.githubusercontent.com","objects.githubusercontent.com"];
let i=0;
(function next(){
  if(i>=hosts.length) return;
  const h=hosts[i++];
  dns.lookup(h,{all:true},(e,a)=>{
    if(e) console.log("  "+h.padEnd(32)+" -> 解析失败 "+e.code);
    else console.log("  "+h.padEnd(32)+" -> "+a.map(x=>x.address).join(", "));
    next();
  });
})();
' 2>&1
fi
printf '  resolv.conf: %s\n' "$(grep -v '^#' /etc/resolv.conf 2>/dev/null | tr '\n' ' ')"

hr '2. TCP 443 建连（8 秒超时）'
if [ "$node_ok" = 1 ]; then
  node -e '
const net=require("net");
const targets=[["github.com",443],["api.github.com",443],["github.com",22]];
let i=0;
(function next(){
  if(i>=targets.length) return;
  const [h,p]=targets[i++];
  const t0=Date.now();
  const s=net.connect({host:h,port:p});
  const done=(msg)=>{console.log("  "+h+":"+p+" -> "+msg+" ("+(Date.now()-t0)+"ms)"); s.destroy(); next();};
  s.setTimeout(8000);
  s.on("connect",()=>done("连通"));
  s.on("timeout",()=>done("超时"));
  s.on("error",e=>done("失败 "+e.code));
})();
' 2>&1
fi

hr '3. HTTPS 请求状态'
if [ "$node_ok" = 1 ]; then
  node -e '
const urls=["https://github.com","https://api.github.com","https://codeload.github.com","https://raw.githubusercontent.com"];
let i=0;
(function next(){
  if(i>=urls.length) return;
  const u=urls[i++];
  const t0=Date.now();
  fetch(u,{method:"GET",redirect:"manual",signal:AbortSignal.timeout(12000)})
    .then(r=>{console.log("  "+u.padEnd(38)+" HTTP "+r.status+"  ("+(Date.now()-t0)+"ms)"); next();})
    .catch(e=>{console.log("  "+u.padEnd(38)+" 失败 "+(e.cause&&e.cause.code?e.cause.code:e.name)+"  ("+(Date.now()-t0)+"ms)"); next();});
})();
' 2>&1
fi

hr '4. git 协议实测'
if command -v git >/dev/null 2>&1; then
  out=$(GIT_TERMINAL_PROMPT=0 timeout 45 git ls-remote --heads https://github.com/git/git.git 2>&1 | head -3)
  rc=$?
  printf '  git/git（公开仓库） 退出码 %s\n' "$rc"
  printf '%s\n' "$out" | sed 's/^/    /'
else
  printf '  git 不可用\n'
fi

hr '5. 判定参考'
cat <<'EOF'
  DNS 有结果 + TCP 连通 + HTTP 200  → 网络正常；若 git 失败，多半是 TLS/代理/凭据问题
  DNS 有结果 + TCP 超时            → 出口被拦，需要代理或等网络恢复
  DNS 解析失败                     → 解析被污染，需换 DNS（如 223.5.5.5）
  HTTP 000/ERR 但 TCP 连通          → TLS 握手被重置，常见于网络干扰

  仅 github.com 不通、npm registry 正常时，pnpm install 仍可继续，
  只影响「克隆与推送」这一步；可以用镜像或代理绕开。
EOF

printf '\n诊断结束。把以上输出整段贴回来即可。\n\n'