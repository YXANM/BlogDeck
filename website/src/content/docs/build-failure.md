---
title: 构建失败常见原因
description: 构建脚本用退出码 1/2/3/4 区分目录、加密、Astro 编译和 pagefind 四类失败，先看码再看日志尾部。
updated: 2026-12-13
---

构建失败几乎都能量化定位：先看**退出码**，再看**日志最后 20 行**，最后看 App 给出的**失败定位卡片**。不要从头读整份日志，那通常是几百行依赖安装输出。

## 先拿到两样东西

1. **构建日志**：`/storage/emulated/0/BlogDeck/logs/build.log`，App 的构建页也能直接看尾部。
2. **失败定位卡片**：构建失败后出现在构建页，会把日志里带 ✕ 的那一行对应的文件与行号摘出来。

## 退出码的含义

构建脚本失败时会在日志里写明退出码：

```text
[20:55:30] ✕ 构建失败，退出码 3（1=目录问题 2=加密脚本 3=astro build 4=pagefind）
```

| 退出码 | 失败环节 | 典型原因 |
| --- | --- | --- |
| `1` | 目录问题 | 仓库目录不存在、`posts/` 或 `private-src/` 缺失、没有写权限、磁盘满 |
| `2` | 加密脚本 | 加密文章正文为空、密码不合规、密文回写 `posts/` 失败 |
| `3` | `astro build` | frontmatter 写坏、图片路径不对、模板/组件报错、`Could not find Sharp` |
| `4` | `pagefind` | 搜索索引生成失败（safe 档会跳过这一步） |

## 退出码 1：目录问题

先确认仓库根目录本身：

- 设置 → 仓库 里的本地目录是否还存在（改过目录名、移动过文件夹都会失效）；
- 仓库里是否有 `src/content/posts/`，加密文章还要有 `src/content/private-src/`；
- “所有文件访问”权限是否还在，重装 App 后会被收走；
- 手机剩余空间是否够用（`ENOSPC`）。

目录问题不需要重新构建来验证，改完路径或权限后直接再点一次构建即可。

## 退出码 2：加密脚本

只和加密文章有关：

```text
[encrypt] private-src/secret.md: body is empty, skipped
[encrypt] password too short (min 4 chars)
[encrypt] write posts/secret.md failed
```

- 正文不能为空，空白正文会被跳过；
- 文章密码至少 4 个字符，且不能带空格；
- 回写失败通常是 `posts/` 不可写或磁盘满。

构建成功后会显示**密文核对**：`private-src` 与 `posts` 的密文必须一一对上，显示“缺密文”说明加密没跑完。

## 退出码 3：astro build

内容错误和模板错误都在这一步，日志里会有第一处 `error` 和文件路径。

- **frontmatter 写坏**：`tags:` 后面空着、日期不是 `YYYY-MM-DD`、`title` 为空、字段重复或用 Tab 缩进。用属性面板改字段能避免大部分问题。
- **图片路径不对**：普通文章用相对路径，加密文章只能用 `/images/...`；还要注意大小写。
- **`Could not find Sharp`**：手机端 native 档跑不通，这是已知限制。native / wasm 档位置灰，用 safe 档；图片优化交给 Cloudflare Pages。
- **模板或组件报错**：日志会给出组件名和行号，多半是最近改过的文章用了未启用的语法。

<div class="callout callout-tip"><strong>首次构建慢是正常的：</strong>第一次要下载并安装依赖，2–3 分钟很常见。之后的构建通常 1 分钟左右。构建期间通知栏会有“正在构建”的前台服务通知。</div>

## 退出码 4：pagefind

pagefind 是构建后的搜索索引步骤。手机上有两个档位差异：

- **safe 档**跳过 pagefind，所以正常不会看到退出码 4；
- 只有在 native 档等会跑 pagefind 的场景才会遇到，通常是索引路径或磁盘空间问题。

遇到时回到 safe 档，把搜索索引交给 Cloudflare Pages 的构建环境。

## 还卡住时

先看日志最后 20 行，再按下面顺序收窄：

1. 只留一篇出错的文章，其他文章临时移出 `posts/`，确认是不是单篇内容问题。
2. 在 Termux 里手动进仓库目录跑一次 `pnpm build`，把 App 调度和 Astro 本身分开排查。
3. 上一次构建异常退出可能留下单实例锁，重启 Termux 再试。
4. 反馈时附上：退出码、日志最后 20 行、出错文章的 frontmatter（打码敏感字段）、机型和 Android 版本。

其它构建前的问题，见[构建与失败定位](/docs/build)；权限相关见[Termux 权限与后台存活](/docs/termux-permissions)。
