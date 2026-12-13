package top.yxanm.blogdeck.data.prefs

import android.content.Context
import top.yxanm.blogdeck.data.build.BuildTier
import top.yxanm.blogdeck.data.security.AppLock
import top.yxanm.blogdeck.data.secret.SecretStore
import top.yxanm.blogdeck.git.BuildRecord

/**
 * 一期的配置直接走 SharedPreferences：字段少、改动少，DataStore 的 Flow 在这里换不来收益。
 * token 这种敏感值不放这里，统一进 SecretStore（Keystore 加密）。
 */
object AppConfig {

    private const val PREFS = "blogdeck_config"
    private const val K_REPO_PATH = "repo_path"
    private const val K_REMOTE = "remote_https"
    private const val K_BRANCH = "branch"
    private const val K_GIT_USER = "git_user"
    private const val K_TOKEN = "git_token"
    private const val K_LAST_BUILD_EXIT = "last_build_exit"
    private const val K_LAST_BUILD_AT = "last_build_at"
    private const val K_SECRET_PASS = "secret_pass"
    private const val K_LEGACY_BACKUP_PASS = "backup_pass"
    private const val K_BUILD_TIER = "build_tier"
    private const val K_APP_LOCK = "app_lock"
    private const val K_APP_LOCK_GRACE = "app_lock_grace"
    private const val K_CF_ACCOUNT = "cloudflare_account_id"
    private const val K_CF_PROJECT = "cloudflare_project"
    private const val K_CF_TOKEN = "cloudflare_token"

    const val DEFAULT_REPO_PATH = "/storage/emulated/0/BlogDeck/myblog"
    const val DEFAULT_REMOTE = "https://github.com/your-name/your-blog.git"
    const val DEFAULT_BRANCH = "main"

    /** 构建档位：手机上只有 safe 能跑（native 缺 sharp / pagefind 的 android 二进制） */
    const val TIER_SAFE = BuildTier.SAFE
    const val TIER_NATIVE = BuildTier.NATIVE
    const val TIER_WASM = BuildTier.WASM

    fun repoPath(context: Context): String =
        prefs(context).getString(K_REPO_PATH, DEFAULT_REPO_PATH) ?: DEFAULT_REPO_PATH

    fun remote(context: Context): String =
        prefs(context).getString(K_REMOTE, DEFAULT_REMOTE) ?: DEFAULT_REMOTE

    fun branch(context: Context): String =
        prefs(context).getString(K_BRANCH, DEFAULT_BRANCH) ?: DEFAULT_BRANCH

    fun gitUser(context: Context): String =
        prefs(context).getString(K_GIT_USER, "") ?: ""

    fun setRemote(context: Context, url: String) =
        prefs(context).edit().putString(K_REMOTE, url.trim()).apply()

    fun setRepoPath(context: Context, path: String) =
        prefs(context).edit().putString(K_REPO_PATH, path.trim()).apply()

    fun setBranch(context: Context, branch: String) =
        prefs(context).edit().putString(K_BRANCH, branch.trim()).apply()

    fun setGitUser(context: Context, user: String) =
        prefs(context).edit().putString(K_GIT_USER, user.trim()).apply()

    fun token(context: Context): String? = SecretStore.get(context, K_TOKEN)

    fun saveToken(context: Context, token: String) = SecretStore.put(context, K_TOKEN, token.trim())

    fun clearToken(context: Context) = SecretStore.remove(context, K_TOKEN)

    fun hasToken(context: Context): Boolean =
        SecretStore.status(context, K_TOKEN) == SecretStore.Status.READABLE

    /** 有密文但解不开：多半是重装/换机后 Keystore 密钥没了，界面要说清而不是显示「已保存」 */
    fun tokenUnreadable(context: Context): Boolean =
        SecretStore.status(context, K_TOKEN) == SecretStore.Status.UNREADABLE

    // ---- 构建记录：推送软门禁要用「上次构建成功了吗、是不是在最新提交上」 ----

    /** 记一次构建结果。`atMillis` 传日志文件的 mtime —— 在别的页面跑完的构建也算数 */
    fun recordBuild(context: Context, exitCode: Int, atMillis: Long) =
        prefs(context).edit()
            .putInt(K_LAST_BUILD_EXIT, exitCode)
            .putLong(K_LAST_BUILD_AT, atMillis)
            .apply()

    fun lastBuild(context: Context): BuildRecord? {
        val p = prefs(context)
        if (!p.contains(K_LAST_BUILD_EXIT)) return null
        return BuildRecord(p.getInt(K_LAST_BUILD_EXIT, 0), p.getLong(K_LAST_BUILD_AT, 0L))
    }

    // ---- 加密口令：一份口令同时管「private-src 明文包」和「本地解密预览」 ----
    // T3.6 曾经是单独一套「备份口令」，T3.7 统一成一份；读到旧键就顺手迁移。

    fun secretPassword(context: Context): String? {
        SecretStore.get(context, K_SECRET_PASS)?.let { return it }
        val legacy = SecretStore.get(context, K_LEGACY_BACKUP_PASS) ?: return null
        SecretStore.put(context, K_SECRET_PASS, legacy)
        SecretStore.remove(context, K_LEGACY_BACKUP_PASS)
        return legacy
    }

    fun saveSecretPassword(context: Context, pass: String) {
        SecretStore.put(context, K_SECRET_PASS, pass.trim())
        // 旧键留着只会让「到底改的是哪一份」变模糊
        SecretStore.remove(context, K_LEGACY_BACKUP_PASS)
    }

    fun hasSecretPassword(context: Context): Boolean =
        SecretStore.status(context, K_SECRET_PASS) == SecretStore.Status.READABLE ||
            SecretStore.status(context, K_LEGACY_BACKUP_PASS) == SecretStore.Status.READABLE

    fun secretPasswordUnreadable(context: Context): Boolean =
        SecretStore.status(context, K_SECRET_PASS) == SecretStore.Status.UNREADABLE ||
            SecretStore.status(context, K_LEGACY_BACKUP_PASS) == SecretStore.Status.UNREADABLE

    fun clearSecretPassword(context: Context) {
        SecretStore.remove(context, K_SECRET_PASS)
        SecretStore.remove(context, K_LEGACY_BACKUP_PASS)
    }

    // 备份流程沿用的名字（T3.6 的调用点不必改语义）
    fun backupPassword(context: Context): String? = secretPassword(context)

    fun saveBackupPassword(context: Context, pass: String) = saveSecretPassword(context, pass)

    fun hasBackupPassword(context: Context): Boolean = hasSecretPassword(context)

    // ---- 构建档位 ----

    fun buildTier(context: Context): String {
        val stored = prefs(context).getString(K_BUILD_TIER, TIER_SAFE)
        val resolved = BuildTier.resolve(stored)
        // 存量里可能还写着 native（重装前存下的），读到就顺手改成 safe，别让配置文件留个假值
        if (stored != resolved) prefs(context).edit().putString(K_BUILD_TIER, resolved).apply()
        return resolved
    }

    fun setBuildTier(context: Context, tier: String) =
        prefs(context).edit().putString(K_BUILD_TIER, BuildTier.resolve(tier)).apply()

    // ---- 应用锁 ----

    fun appLockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(K_APP_LOCK, false)

    fun setAppLockEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(K_APP_LOCK, enabled).apply()

    /** 离开多久以内回来不重锁，默认 1 分钟 */
    fun appLockGrace(context: Context): Long =
        prefs(context).getLong(K_APP_LOCK_GRACE, AppLock.GRACE_1MIN)

    fun setAppLockGrace(context: Context, millis: Long) =
        prefs(context).edit().putLong(K_APP_LOCK_GRACE, millis).apply()

    // ---- Cloudflare Pages 部署状态（T5.1）----
    // 账号 ID 与项目名不是秘密，放普通 prefs；只有 Pages: Read 的 Token 进 Keystore。

    fun cloudflareAccountId(context: Context): String =
        prefs(context).getString(K_CF_ACCOUNT, "") ?: ""

    fun setCloudflareAccountId(context: Context, value: String) =
        prefs(context).edit().putString(K_CF_ACCOUNT, value.trim()).apply()

    fun cloudflareProjectName(context: Context): String =
        prefs(context).getString(K_CF_PROJECT, "") ?: ""

    fun setCloudflareProjectName(context: Context, value: String) =
        prefs(context).edit().putString(K_CF_PROJECT, value.trim()).apply()

    fun cloudflareToken(context: Context): String? = SecretStore.get(context, K_CF_TOKEN)

    fun saveCloudflareToken(context: Context, token: String) =
        SecretStore.put(context, K_CF_TOKEN, token.trim())

    fun hasCloudflareToken(context: Context): Boolean =
        SecretStore.status(context, K_CF_TOKEN) == SecretStore.Status.READABLE

    fun cloudflareTokenUnreadable(context: Context): Boolean =
        SecretStore.status(context, K_CF_TOKEN) == SecretStore.Status.UNREADABLE

    fun cloudflareConfigured(context: Context): Boolean =
        cloudflareAccountId(context).isNotBlank() &&
            cloudflareProjectName(context).isNotBlank() &&
            hasCloudflareToken(context)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}