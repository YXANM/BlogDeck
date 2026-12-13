---
title: Termux 权限与后台存活
description: RUN_COMMAND 授权、电池白名单、共享存储权限，以及重装 App 之后为什么会“什么都没了”。
updated: 2026-12-13
---

手机上跑构建，等于把一套 Linux 工具链塞进一个会被系统随手杀掉的进程里。Android 的省电策略是第一大敌人，权限是第二大。

## 四项必备授权

| 授权 | 位置 | 缺了会怎样 |
| --- | --- | --- |
| 所有文件访问 | 设置 → 应用 → BlogDeck → 权限 | 文章列表 0 篇、仓库未就绪 |
| 通知（Android 13+） | 同上 | 构建能跑，但看不到进度通知 |
| 电池不受限制 | 设置 → 应用 → BlogDeck → 电池 | 后台构建被中断，卡在某个百分比 |
| RUN_COMMAND | Termux 里的 `allow-external-apps` | 点构建没反应，一直 0% |

厂商系统（MIUI、ColorOS、EMUI 等）还常有一个“后台高耗电 / 自启动”独立开关，一并放行。

## RUN_COMMAND 授权

它不是系统权限，而是 Termux 的一个配置项：

```bash
mkdir -p ~/.termux
echo "allow-external-apps = true" >> ~/.termux/termux.properties
termux-reload-settings
```

- 只写一次，重复追加不会有额外好处。
- 必须执行 `termux-reload-settings`，否则改了也不生效。
- Termux 从 F-Droid / GitHub 安装的版本才稳定支持；商店版可能行为不一致。

## 后台存活

构建期间 App 会启动前台服务，通知栏显示进度。但如果系统把 Termux 冻结，构建会停在中途。

几个实用设置：

- 把 BlogDeck 和 Termux 都加入电池优化白名单；
- 不要在构建时手动“清理后台”；
- 构建期间保持屏幕亮着，或至少不要切换到重负载应用；
- 长时间构建建议插着电源，省电模式会限制 CPU。

## “卡在 0% / 按钮没反应”的排查顺序

1. Termux 是否安装；
2. 是否给了 RUN_COMMAND（`allow-external-apps` + reload）；
3. 电池优化是否放行；
4. 上一次构建是否异常退出，留下了单实例锁 —— 看一眼 `/storage/emulated/0/BlogDeck/logs/build.log` 的最后几行；
5. 重启 Termux 再试。

## 重装之后为什么像“从零开始”

卸载 App 会做两件你可能没预期的事：

1. **销毁 Keystore 密钥** → 原来的 PAT 和加密口令密文变成“需重填”。这不是数据丢失。
2. **收走所有运行时授权** → 所有文件访问、RUN_COMMAND、电池白名单都要重新给。

仓库和文章本身还在共享存储里，重新授权后回到文章页刷新就能看到。

<div class="callout callout-tip"><strong>换机建议：</strong>先用「设置 → 备份」生成一份最新备份，再在新机上授权、填路径、恢复备份，最后重填 Token 与口令。</div>
