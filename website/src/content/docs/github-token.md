---
title: 获取 GitHub Token
description: 申请 fine-grained PAT，只给一个博客仓库的 Contents 读写权限，并正确保存到 BlogDeck 的 Keystore 里。
updated: 2026-12-13
---

推送需要凭证。BlogDeck 不接受账号密码，只使用 GitHub 的个人访问令牌（PAT）。这一篇讲清楚怎么申请一个**权限最小、只对一个仓库生效**的令牌。

## 选哪种令牌

GitHub 现在有两种 PAT：

| 类型 | 权限粒度 | 是否推荐 |
| --- | --- | --- |
| Fine-grained token | 可以按仓库、按权限项精确授权 | ✅ 推荐 |
| Classic token | 按 scope 授权，`repo` 会覆盖你名下所有仓库 | ⚠️ 仅在无法使用 fine-grained 时 |

原因很直接：手机是一个容易丢的设备。如果令牌能写你所有仓库，丢一次就是全局事故。

## 申请 Fine-grained PAT

1. 打开 GitHub，右上角头像 → **Settings**。
2. 左侧最下方 → **Developer settings**。
3. **Personal access tokens** → **Fine-grained tokens** → **Generate new token**。
4. **Token name** 填一个能认出来的名字，例如 `blogdeck-android`。
5. **Expiration** 选一个合理的期限（90 天就很够用，到期重新生成即可）。
6. **Repository access** 选 **Only select repositories**，只勾选你的博客仓库。
7. **Permissions** → 展开 **Repository permissions** → 找到 **Contents**，设为 **Read and write**。其他权限一律保持 **No access**。
8. 点 **Generate token**，复制那串以 `github_pat_` 开头的值。

<div class="callout callout-danger"><strong>只勾 Contents：</strong>不需要 Actions、Administration、Metadata 以外的任何权限。Metadata 是 GitHub 自动附带的只读项，留着即可。多给的每一项权限，都会扩大令牌泄露后的影响面。</div>

## 填进 BlogDeck

进入 **设置 → 安全 → GitHub Token**，粘贴令牌，保存。

- 令牌会用 Android Keystore 加密后落盘，设置页只显示“已保存 / 修改”，**不会回显明文**。
- 保存后你可以随时替换，但看不到原值。怀疑泄露就直接去 GitHub 撤销，再生成新的。
- 卸载 App 会销毁 Keystore 密钥，原来的密文会变成“需重填”。这是正常现象，重新粘一次即可。

## 验证令牌是否可用

最快的验证方式是走一遍真实流程：

1. 仓库页能看到当前分支与远程地址。
2. 点一次 **拉取**，不报 401 / 403。
3. 随便改一个字，**提交**，再点 **推送**，日志里出现提交号。

如果拉取就报 401，通常是令牌复制时带了空格；报 403 则是权限没给够（Contents 只给了 Read）。

## 常见问题

**提示 `Support for password authentication was removed`**

说明填的不是 PAT，或者填了账号密码。重新生成 fine-grained token，确认前缀是 `github_pat_`。

**推送成功但仓库里看不到提交**

检查推送的目标分支是否和仓库默认分支一致。仓库页顶部会显示当前分支，切换分支只在本地已有分支之间进行。

**令牌过期了怎么办**

GitHub 会在过期前邮件提醒。过期后推送会返回 401，重新生成一个填进去即可，不需要改动其他设置。

## 安全提醒

- 不要把令牌贴进聊天记录、issue、截图或备份压缩包。
- 不要在公共 Wi-Fi 下反复重试推送，先确认网络是否可用，见[网络与 GitHub 连通性](/docs/network)。
- 怀疑泄露时，第一动作是在 GitHub 上 **Revoke**，而不是先排查。
