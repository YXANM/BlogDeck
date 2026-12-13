# BlogDeck

BlogDeck 是一个面向 Astro / Fuwari 博客的 Android 端管理工具：在手机上写 Markdown、预览、构建、提交并推送博客仓库，再回到 App 里看 Cloudflare Pages 的部署结果。

它不是通用 Markdown 编辑器，而是「一个人的博客工作台」——所有操作都围绕一个本地 Git 仓库展开，不依赖云端账号体系。

## 功能概览

- **文章管理**：按 frontmatter 解析已发布 / 草稿 / 加密三类文章，支持新建、改名（含旧链接批量改写）、删除、图片插入。
- **编辑器**：Markdown 高亮、片段面板、frontmatter 表单、本地解密预览（加密文章不用上线也能看明文）。
- **加密文章**：PBKDF2 + AES-GCM 口令加密，构建后核对「明文源 ↔ 密文产物」一一对应；口令只存在本地加密存储里。
- **构建**：调用 Termux 里的 npm / pnpm / astro 执行构建，分 safe / native / wasm 档；构建期间用前台服务 + 唤醒锁保活，日志轮转保留。
- **Git**：拉取（只接受快进）、提交（含提交门禁，拦截明文私密源、构建产物、密钥）、推送；推送前自动备份。
- **Cloudflare Pages**：读取部署状态，推送后可直达面板确认线上是否生效。
- **安全**：Git token、Cloudflare token 走 Android Keystore 加密存储；可选应用锁（生物识别）。

## 环境要求

| 项 | 要求 |
|---|---|
| 编译 | Android Studio（AGP + Kotlin Compose），JDK 11+，compileSdk 37，minSdk 26 |
| 运行 | Android 8.0 及以上 |
| 构建后端 | Termux（`com.termux`），需开启 `allow-external-apps`，并装好 Node / pnpm |
| 博客仓库 | Astro + Fuwari 结构，文章位于 `src/content/posts` |

## 构建

```bash
git clone https://github.com/YXANM/BlogDeck.git
cd BlogDeck
./gradlew assembleDebug
```

安装包输出在 `app/build/outputs/apk/`。首次启动后，在「设置」里填仓库路径、远程地址、分支、Git token，以及可选的 Cloudflare 账号 / 项目 / API token。

## 目录结构

```
app/src/main/java/top/yxanm/blogdeck/
├── data/          # 文章、构建、备份、站点配置、密钥、Termux 等数据层
├── git/           # JGit 封装与提交门禁
├── service/       # 构建保活前台服务
└── ui/            # Compose 界面：首页、文章、编辑器、仓库、设置
app/src/main/assets/preview/   # 内置 Markdown 预览（markdown-it + KaTeX）
scripts/           # 配合博客仓库使用的加密 / 构建 / 预览脚本
```

## 说明

- 内置的 `markdown-it` 与 `KaTeX` 为 MIT 协议第三方资源，随 assets 一起分发。
- 仓库不包含任何个人配置、令牌、签名文件或站点内容；相关值请在使用时自行填写。
- 版本：v1.0.0（versionCode 2）。
- 发布包用工程根目录 `keystore.properties` 里的私钥签名；该文件与密钥文件不入库，换机时自行迁移。

## 许可

本项目采用 [MIT License](LICENSE) 开源。你可以自由使用、修改、分发，包括商用，保留版权声明与许可声明即可。项目不提供任何形式的担保。
