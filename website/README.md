# BlogDeck 官网与帮助文档站

Astro + Tailwind CSS 静态站点，包含：

- `/` 单页滚动 Landing Page（含「开源」板块与版本日志）
- `/docs` 帮助文档首页
- `/docs/[slug]` 14 篇帮助文档（`src/content/docs/*.md`）

零 UI 框架依赖，只用 Astro 与 Tailwind CSS。构建产物是纯静态文件，可直接放 Cloudflare Pages / GitHub Pages。

## 站点事实与链接

仓库相关的一切都集中在 `src/data/site.ts`，改版本号只动这一个文件：`repo`（仓库 / Issues / License 地址、许可名称）与 `release`（版本号、APK 直链、文件名、体积、SHA-256、发布日期）。

当前指向：

| 项 | 值 |
| --- | --- |
| 仓库 | <https://github.com/YXANM/BlogDeck>（public，MIT） |
| 发布页 | <https://github.com/YXANM/BlogDeck/releases/tag/v1.0.0> |
| APK | `BlogDeck-v1.0.0.apk`，3.77 MB，Release 签名 |
| SHA-256 | `CECC19DDDB04F2797EC39708E8B875E6794ECE4F9AA772FB2ABC4839DCFFA2B6` |

导航栏的「下载 APK」、Hero 主按钮、页脚 GitHub / MIT License、开源板块的 Issues 与 Pull requests 都由这份数据生成，不要再在页面里手写地址。

## 线上地址与部署

站点已部署到仓库自带的 GitHub Pages：

| 项 | 值 |
| --- | --- |
| 站点 | <https://yxanm.github.io/BlogDeck/> |
| 文档 | <https://yxanm.github.io/BlogDeck/docs/> |
| 工作流 | `.github/workflows/deploy-site.yml` |
| 触发 | push 到 `main` 且改动 `website/**`（或手动 workflow_dispatch） |

GitHub Pages 的项目站根路径由仓库名决定，所以 `astro.config.mjs` 里写死了 `site: 'https://yxanm.github.io'`、`base: '/BlogDeck'`。**页面里的站内链接不要手写 `/docs`**：

- `.astro` / `.ts` 里用 `src/lib/site-url.ts` 的 `href('/docs')`，会自动加 base；
- Markdown 正文里的 `[..](/docs/x)`、`![](/shots/x.webp)`、`<img src="/shots/x.webp">` 由 `astro.config.mjs` 里的 `remarkBasePaths` 统一补前缀，不用手改。

首次部署需要在仓库 **Settings → Pages → Build and deployment → Source** 选 **GitHub Actions**（工作流里的 `enablement: true` 会尝试自动开启，失败时手动点一次即可）。换成自定义域名时改 `SITE` 与把 `BASE` 改回 `'/'`，再重新部署。

## 本地运行

```bash
cd website
npm install
npm run dev      # http://localhost:4321/BlogDeck/
npm run build    # 输出到 dist/
npm run preview  # 预览 dist，同样挂在 /BlogDeck 下
```

需要 Node 18+（本机验证用的 Node 22）。注意因为设了 `base`，本地预览也要带上 `/BlogDeck/` 路径。

## 目录结构

```text
website/
├─ astro.config.mjs          # 站点配置、Tailwind 插件、代码块主题
├─ public/icon/*.png          # 应用图标（导航、页脚、favicon、apple-touch）
├─ public/shots/*.webp        # 真机截图（已裁状态栏）
└─ src/
   ├─ layouts/Layout.astro   # 全站共用骨架：导航 + 页脚 + 字体
   ├─ components/
   │  ├─ SiteHeader.astro    # 顶部导航（landing / docs 两种中间区）
   │  ├─ SiteFooter.astro    # 页脚
   │  ├─ DocsNav.astro       # 分组导航（侧边栏与抽屉共用）
   │  ├─ DocsSidebar.astro   # 桌面固定侧栏 + 移动端抽屉
   │  └─ Placeholder.astro   # 灰色截图占位
   ├─ data/site.ts           # 仓库 / 版本 / APK 链接与校验值
   ├─ data/docs.ts           # 侧边栏 / 文档首页 / 上一页下一页的唯一数据源
   ├─ content.config.ts      # 文档集合 schema
   ├─ content/docs/*.md      # 文档正文
   ├─ pages/index.astro      # Landing Page
   ├─ pages/docs/index.astro # 文档首页
   ├─ pages/docs/[slug].astro# 文档详情（getStaticPaths）
   └─ styles/global.css      # Tailwind 引入、设计令牌、正文排版、Callout
```

## 新增一篇文档

1. 在 `src/content/docs/` 新建 `<slug>.md`，文件名就是路由：

```md
---
title: 标题
description: 一句话摘要，用于 meta 和文档首页卡片
updated: 2026-12-13
---

## 小节标题

正文……
```

2. 在 `src/data/docs.ts` 对应分组里加一条 `{ slug, title, summary }`。
3. 侧边栏、文档首页卡片、上一页 / 下一页会自动更新。

## 替换截图占位

`Placeholder.astro` 支持 `src` 参数。把真机截图放进 `public/shots/`，然后：

```astro
<Placeholder label="构建控制台界面" src="/shots/home.webp" />
```

不传 `src` 时继续渲染灰色占位（`bg-zinc-200` + `aspect-ratio`）。

当前已接入的素材（全部来自 `docs/shots`、`docs/icon`，原目录未改动，只做了裁切）：

| 文件 | 来源 | 处理 |
| --- | --- | --- |
| `public/shots/home.webp` | `138-deployment-live.png` | 裁掉状态栏与手势条，缩到 780px 宽 |
| `public/shots/panel.webp` | `15-home-live.png` | 同上，并用背景色盖掉了仓库地址一行 |
| `public/shots/editor.webp` | `17-editor.png` | 同裁切规则 |
| `public/shots/build.webp` | `11-build-success.png` | 同裁切规则 |
| `public/icon/app-icon-256.png` | `ic_launcher_round_1024.png` | 圆形透明底，256px，用于导航与页脚 |
| `public/icon/favicon-64.png` | 同上 | 64px，站点图标 |
| `public/icon/apple-touch-icon.png` | 同上 | 180px |

新增截图时沿用同一套规则：**先裁掉状态栏和底部手势条**（源图 1260×2800，裁掉顶部 115px、底部 40px），再缩放，避免把通知图标、时间、电量、个人仓库地址带进页面。四张图统一转成 WebP（quality 84），合计约 250KB。

## 正文写作约定

- 普通引用 `>` 会渲染成蓝色提示框。
- 需要黄色「警告」或红色「红线」样式时用原始 HTML，容器内不要留空行：

```html
<div class="callout callout-warn"><strong>注意：</strong>不要在共享存储里装依赖。</div>
<div class="callout callout-danger"><strong>红线：</strong>private-src 永不进 Git。</div>
```

- 代码块统一深色（shiki `github-dark`），内联代码是浅灰胶囊。

## 设计令牌

集中在 `src/styles/global.css` 的 `@theme` 里：

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `--color-brand` | `#2F6FED` | 主按钮、链接、激活态 |
| `--color-brand-dark` | `#1F56C4` | hover |
| `--color-brand-soft` | `#EEF3FE` | 提示框、文档导航激活底 |
| `--font-sans` | Inter + 系统中文字体 | 全站字体 |

用法：`bg-brand`、`text-brand`、`hover:bg-brand-dark`。

## 待办（预留）

- 文档全文搜索：目前侧边栏底部标注“即将上线”，接 pagefind 即可。
- 自定义域名：现在用的是 Pages 默认域名 `yxanm.github.io/BlogDeck`；绑域名时同步改 `astro.config.mjs` 的 `SITE`、`BASE='/'`。
- 版本迭代：发新 Release 时改 `src/data/site.ts` 的 `release` 字段，并在 `index.astro` 的版本日志里加一条。
- 演示区截图 `build.webp` 里 native / wasm 档位仍显示为可点样式，而文档口径是“手机只跑 safe”，后续换用 `100-safe-build-ok.png` 可对齐。
