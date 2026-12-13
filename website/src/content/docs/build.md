---
title: 构建与失败定位
description: safe 档构建做了什么、日志在哪、密文核对怎么读，以及构建失败时第一条该看什么。
updated: 2026-12-13
---

构建是把 Markdown 变成静态网页的那一步，在手机上由 Termux 里的 Astro 完成。BlogDeck 负责调度、收集日志、归纳失败原因。

## 只有 safe 档

App 里能看到三个档位，但 native / wasm 是置灰的，手机上只跑 **safe**：

- 图片原样输出，不做 sharp 压缩；
- 跳过 pagefind 搜索索引；
- 图片优化和搜索索引交给 Cloudflare Pages 的构建环境。

这是已知限制，不是配置错误。不要试图在手机上装 sharp —— 共享存储没有执行权限，native 模块跑不起来。

## 发起构建

在文章页或面板点「开始构建」。构建期间：

- 通知栏出现“正在构建”的前台服务通知（拒绝通知权限也能构建，只是看不到进度）；
- 构建页实时刷新日志尾部；
- 首次构建约 2–3 分钟（要装依赖），之后通常 1 分钟左右。

成功后面板会显示页数、耗时、退出码。

<figure class="doc-shot"><img src="/shots/build.webp" alt="构建页：safe 档构建完成 14 个页面，耗时 66 秒，日志显示构建成功"><figcaption>safe 档构建成功：14 个页面、66 秒，尾部会回写产物与日志路径</figcaption></figure>

## 密文核对

如果仓库里有加密文章，构建成功后会多一块“密文核对”：

```text
[audit] private-src/secret.md → posts/secret.md  ✅
[audit] private-src/notes.md  → 缺密文           ❌
```

- 一一对上才算通过。
- 显示“缺密文”说明构建没跑到加密回写那一步，去看日志里 `[encrypt]` 开头的行。
- 显示“多余密文”通常是改了文件名但旧密文还留在 `posts/`，删掉旧的再构建。

## 日志在哪

```text
/storage/emulated/0/BlogDeck/logs/build.log
```

构建页可以直接看尾部 30 行。排查时只需要最后 20 行加一个退出码，完整日志一般不用读。

## 失败时先看什么

1. **退出码**：`1` 目录问题、`2` 加密脚本、`3` astro build、`4` pagefind。
2. **失败定位卡片**：会标出失败阶段和首个错误行。
3. 具体原因逐个对照：[构建失败常见原因](/docs/build-failure)。

<div class="callout callout-tip"><strong>构建成功不等于线上已更新：</strong>构建只产出本地 `dist`。要线上生效，还得提交、推送、等 Cloudflare Pages 部署完成。顺序见[提交门禁与推送](/docs/commit-push)。</div>

## 什么时候需要重新构建

- 改了正文、frontmatter、图片；
- 改了站点配置（播放器、关于页）；
- 推送前，确保本地产物和源码一致。

只是提交和推送不需要重新构建，但推送前的软门禁会检查“上次构建后是否又改过文件”。
