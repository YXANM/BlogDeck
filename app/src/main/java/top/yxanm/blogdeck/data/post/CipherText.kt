package top.yxanm.blogdeck.data.post

import java.security.GeneralSecurityException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 本地解开 `posts/` 里的密文产物（T4.1③）。
 *
 * 参数必须与两处逐位对齐，否则解出来就是一句「口令不对」：
 * - `scripts/encrypt-posts.js`：PBKDF2-SHA256 / 10 万次 / 32 字节密钥，
 *   输出 `base64(salt[16] + iv[12] + 密文 + GCM tag)`
 * - 站点 `src/layouts/PasswordProtection.astro`：WebCrypto 的 `AES-GCM`，tag 128 位
 *
 * 只读：解出来的 HTML 只给预览看，绝不回写文件——正文的加密版本是脚本的产物，
 * APP 里改它没有意义（下次构建会被覆盖），明文只存在 `private-src` 里。
 */
object CipherText {

    const val SALT_LEN = 16
    const val IV_LEN = 12
    const val ITERATIONS = 100_000
    const val KEY_BITS = 256
    const val TAG_BITS = 128

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_ALGORITHM = "PBKDF2WithHmacSHA256"

    sealed interface Attempt {
        data class Ok(val html: String) : Attempt
        data class Failed(val reason: String) : Attempt
    }

    /**
     * 从整篇文件文本里取 base64 密文：跳 frontmatter → 必须以 `<!-- ENCRYPTED` 开头 →
     * 剥掉标记行、去掉换行（有的编辑器会把长 base64 折行）。
     */
    fun payloadOf(fileText: String): String? {
        val body = PostValidator.bodyOf(fileText)
        if (!CipherMarker.isCipherBody(body)) return null
        val payload = CipherMarker.stripMarker(body).filterNot { it.isWhitespace() }
        return payload.ifBlank { null }
    }

    /** 解不开时的原因分得细一点，界面才能说清是「口令不对」还是「文件被改过」 */
    fun decrypt(payload: String, password: String): Attempt {
        val raw = runCatching { Base64.getDecoder().decode(payload) }
            .getOrElse { return Attempt.Failed("这段密文不是合法的 base64，文件可能被改过") }
        val minimum = SALT_LEN + IV_LEN + TAG_BITS / 8
        if (raw.size <= minimum) {
            return Attempt.Failed("密文长度不对：不到 salt+iv+tag 的最小长度，文件可能被截断了")
        }
        val salt = raw.copyOfRange(0, SALT_LEN)
        val iv = raw.copyOfRange(SALT_LEN, SALT_LEN + IV_LEN)
        val cipherBytes = raw.copyOfRange(SALT_LEN + IV_LEN, raw.size)
        return try {
            val keyBytes = SecretKeyFactory.getInstance(KEY_ALGORITHM)
                .generateSecret(PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS))
                .encoded
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(TAG_BITS, iv)
            )
            Attempt.Ok(String(cipher.doFinal(cipherBytes), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            // GCM 校验失败（AEADBadTagException）就是口令不对：密文没有被改动时，只有密钥错才会对不上
            Attempt.Failed("口令不对：GCM 校验没通过，这篇可能用了它自己的 password")
        } catch (e: IllegalArgumentException) {
            Attempt.Failed("解密失败：${e.message ?: "参数不合法"}")
        }
    }
}
