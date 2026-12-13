---
title: 环境准备：Termux 安装与初始化
description: 装对 Termux 版本、跑完初始化脚本，并打开 allow-external-apps，让 BlogDeck 真正能把构建交给手机本地环境。
updated: 2026-12-13
---

BlogDeck 自己不做构建。它只负责编辑、校验和调度，真正把 Markdown 编译成静态网页的是 Termux 里的 Node、pnpm 和 Astro。所以这一篇是整套流程的地基：**Termux 不通，后面所有按钮都不会有反应。**

## 为什么构建要放在 Termux 里

Android 应用运行在受限的沙箱里，跑不了完整的 Node 工具链，也没有可用的符号链接与可执行权限。Termux 提供了一个接近 Linux 的用户空间，能装 Node LTS、Git、pnpm，也能在不 root 的前提下执行 `astro build`。

BlogDeck 通过 Termux 的 `RUN_COMMAND` 接口发起构建命令，再把日志和退出码读回 App。这也是为什么第 2 步里要打开 `allow-external-apps`——没有它，外部应用无法向 Termux 投递命令。

## 第一步：安装 Termux

请使用下面两个来源之一，不要用应用商店版本（通常过旧，包索引也容易失效）：

- F-Droid：<https://f-droid.org/packages/com.termux/>
- GitHub Releases：<https://github.com/termux/termux-app/releases>

安装完成后先打开一次 Termux，等它把基础包跑完，再退出。首次启动会下载 bootstrap，网络差的时候可能要一两分钟。

<div class="callout callout-warn"><strong>不要混装：</strong>F-Droid 版和 GitHub 版签名不同，覆盖安装会失败。已经装过其中一个，就继续用那个来源升级。</div>

## 第二步：一次跑完初始化脚本

把下面整段复制进 Termux，回车执行。逐条执行也可以，但顺序不要打乱。

```bash
pkg update -y && pkg upgrade -y
pkg install nodejs-lts git rsync -y
npm install -g pnpm@9.14.4

termux-setup-storage
mkdir -p /storage/emulated/0/BlogDeck/your-blog
mkdir -p /storage/emulated/0/BlogDeck/logs

mkdir -p ~/.termux
echo "allow-external-apps = true" >> ~/.termux/termux.properties
termux-reload-settings

node -v && pnpm -v && git -v
```

几个容易踩的点：

- `termux-setup-storage` 会弹系统授权框，**必须点“允许”**，否则读不到共享存储里的仓库。
- pnpm 固定 `9.14.4`，不要换成 `@pnpm/exe` 版本，两者在 Termux 下的行为不一致。
- 共享存储（`/storage/emulated/0/...`）不支持符号链接和执行权限，**不要**在那里直接跑 `pnpm install`。BlogDeck 的构建脚本会先把仓库同步到 Termux 私有目录，再执行安装和构建。
- 如果 `pkg install` 长时间卡在下载，先换 Termux 镜像源。这是网络问题，不是 BlogDeck 的问题。

## 第三步：allow-external-apps 到底改了什么

`allow-external-apps = true` 写在 `~/.termux/termux.properties` 里，作用是允许其他 App 通过 `RUN_COMMAND` Intent 向 Termux 投递命令。默认是关闭的，关着的时候 BlogDeck 点“开始构建”会一直停在 0%。

这行只写一次。重复执行上面的脚本会追加多条同样的配置，通常不影响使用，但没必要。写完必须执行 `termux-reload-settings` 才会生效，不用重启 Termux。

确认一下当前配置：

```bash
cat ~/.termux/termux.properties
```

输出里应当能看到 `allow-external-apps = true`。如果文件不存在或内容为空，说明 `mkdir` 或 `echo` 那一步没执行成功。

## 验证环境是否就绪

三条命令都有版本号输出，就算过关：

```text
node -v     # v20.x 或 v22.x
pnpm -v     # 9.14.4
git -v      # 2.x
```

然后在 BlogDeck 里进入 **设置 → 上手检查**，确认这两项是绿的：

| 检查项 | 对应条件 |
| --- | --- |
| Termux 已安装 | 系统里能解析到 Termux 包名 |
| RUN_COMMAND 已授权 | `allow-external-apps = true` 且已 reload |

## 接下来

环境通了以后，去拿一个只对博客仓库生效的 Token：[获取 GitHub Token](/docs/github-token)。然后把仓库放到手机上，见[首次配置与仓库克隆](/docs/first-clone)。
