---
title: 网络与 GitHub 连通性
description: 手机到 github.com:443 不稳定时的表现与处理顺序，以及为什么不要靠反复重试解决网络问题。
updated: 2026-12-13
---

构建不需要网络（依赖装好之后），**推送需要**。绝大多数“推不上去”都是手机到 GitHub 的 HTTPS 链路问题，而不是 App 或 Token 的问题。

## 典型表现

```text
Connection time out: github.com
cannot open git-receive-pack 'https://github.com/...'
Failed to connect to github.com port 443
```

看到这三类，先判断是网络，不是权限：

- 401 / 403 → Token 问题，见[获取 GitHub Token](/docs/github-token)；
- 超时、443 连接失败 → 网络问题，本篇范围内；
- `not a git repository` → 本地目录或 `.git` 有问题，见[首次配置与仓库克隆](/docs/first-clone)。

## 处理顺序

1. **换网络重试一次**：Wi-Fi ↔ 移动网络。部分运营商线路到 GitHub 的握手会间歇性失败。
2. **仍然失败就用电脑推同一个提交**。把手机仓库同步到电脑，在电脑上 `git push`，然后回 App 点「重新读取」。
3. **不要在电脑上重新改一遍再提交**，那会生成两个不同提交，之后合并很麻烦。
4. **不要连续点十几次推送**：每次失败约等 90 秒，并生成一份备份，备份会堆满存储。

<div class="callout callout-warn"><strong>失败是会自动备份的：</strong>推送失败后看到多了一份 <code>blog-&lt;时间&gt;.zip</code>，这是正常行为，不是重复提交。备份多了记得清理。</div>

## 提交是离线的

需要区分两件事：

- **提交**（commit）纯本地，不需要网络，也不需要 Token；
- **推送**（push）才需要 Token 和可用网络。

所以网络断了也不影响你继续写文章、构建、提交，等网络恢复再推送即可。

## 部署状态也需要网络

面板上的 Cloudflare 卡片靠 Pages API 拉取状态。网络不好时会显示“暂无数据”或一直“进行中”。先确认：

- 设置 → 部署 里的账号 ID、项目名、API Token 是否正确；
- Token 是否只有 `Account → Cloudflare Pages → Read`；
- 推送是否成功过 —— 只有推送成功才会有对应的 production 部署。

刚推完先等几十秒再下拉刷新，部署生效本身有延迟。
