---
title: 从源码构建（可选）
description: 用 Android Studio 或命令行编译 BlogDeck，处理 keystore.properties 签名，并说明仓库里没有哪些东西。
updated: 2026-12-13
---

不想装别人签名好的 APK，或者想改点自己的东西，可以直接从源码编译。这一篇只讲「把 APK 打出来」，装机和配置流程见[环境准备](/docs/termux-setup)。

<div class="callout callout-tip"><strong>先说结论：</strong>Android SDK（compileSdk 37）、Gradle Wrapper 都在仓库里，唯一需要你自备的是签名用的 keystore。没有 keystore 也能装，用 debug 签名即可。</div>

## 拿代码

```bash
git clone https://github.com/YXANM/BlogDeck.git
cd BlogDeck
```

仓库是 public 的，只读克隆不需要任何 Token。要提 PR 就 fork 后换成自己的地址。

## 命令行编译

Linux / macOS：

```bash
./gradlew assembleDebug
```

Windows（PowerShell 或 CMD）：

```powershell
.\gradlew.bat assembleDebug
```

产物在：

```
app/build/outputs/apk/debug/app-debug.apk
```

第一次编译要下载 Gradle 与依赖，视网络情况 5–15 分钟；之后增量编译通常一两分钟。

| 项 | 要求 |
| --- | --- |
| JDK | 17 及以上（AGP 8 的硬性要求） |
| Android SDK | compileSdk 37（Android Studio 会提示自动安装） |
| 最低运行版本 | Android 8.0（minSdk 26） |
| 构建工具 | 仓库自带 Gradle Wrapper，不要用系统 Gradle 覆盖 |

<div class="callout callout-warn"><strong>别用错 JDK：</strong>Android Studio 自带的 JBR 一般够用；如果命令行报 <code>Unsupported class file major version</code>，说明 <code>JAVA_HOME</code> 指向了旧 JDK，切到 17 或更高再试。</div>

## 用 Android Studio 打开

1. **File → Open**，选仓库根目录（不是 `app/`）。
2. 等 Gradle Sync 结束，首次会提示安装 compileSdk 37 对应的 SDK Platform。
3. 连上手机，点 Run 直接装 debug 包；或 **Build → Generate Signed App Bundle / APK** 出正式包。

## 签名

发布包用工程根目录的 `keystore.properties` 签名，这个文件**不入库**，格式：

```properties
storeFile=../keystore/blogdeck.jks
storePassword=********
keyAlias=blogdeck
keyPassword=********
```

自己生成一个：

```bash
keytool -genkeypair -v -keystore blogdeck.jks \
  -alias blogdeck -keyalg RSA -keysize 2048 -validity 3650
```

<div class="callout callout-danger"><strong>三样东西永远不要提交：</strong><code>keystore.properties</code>、<code>.jks</code> 密钥文件、任何真实 Token。仓库的提交门禁会拦明文私密源与密钥，但自己 fork 的分支未必有这层保护，提交前先看一眼 <code>git status</code>。</div>

## 仓库里有什么、没有什么

仓库包含：`app/`（Kotlin + Compose 源码）、`scripts/`（配合博客仓库的加密 / 构建 / 预览脚本）、内置 Markdown 预览资源（markdown-it + KaTeX，均为 MIT 协议）。

仓库不包含：你的博客内容、站点配置、Token、Cloudflare 凭据、签名文件。这些都要在装好 App 之后自己填，保存在 Android Keystore 里。

许可为 MIT：可以改、可以商用，保留版权与许可声明即可，不提供担保。
