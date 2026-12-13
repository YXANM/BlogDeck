package top.yxanm.blogdeck.data.secret

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keystore 托管的 AES-GCM 加解密。
 *
 * 密钥本身永远不出 TEE/StrongBox（AndroidKeyStore 里不可导出），落盘的只有
 * `v1:<base64(iv)>:<base64(密文)>`。App 数据被拷走也解不开，因为密钥绑在这台设备上；
 * 反过来卸载重装会连密钥一起没，旧密文就永久作废——这正是我们要的行为，但界面必须能说清
 * 「有密文但读不出来」，不能显示成「已设置」。
 */
object SecretStore {

    private const val KEY_ALIAS = "blogdeck.secret.v1"
    private const val PREFS = "blogdeck_secret"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    /** 密文在、也能解开 */
    enum class Status { ABSENT, READABLE, UNREADABLE }

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): SecretKey {
        val ks = keyStore()
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun put(context: Context, name: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs(context).edit()
            .putString(name, SecretFormat.wrap(cipher.iv, encrypted))
            .apply()
    }

    /** 读不出来（换机、密钥被清、数据被改）时返回 null，调用方按「未设置」处理，不抛。 */
    fun get(context: Context, name: String): String? {
        val payload = prefs(context).getString(name, null) ?: return null
        val envelope = SecretFormat.parse(payload) ?: return null
        val plain = runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, envelope.iv))
            String(cipher.doFinal(envelope.cipherText), Charsets.UTF_8)
        }.getOrNull() ?: return null

        // 老格式（无版本前缀）顺手升级，省得以后再加字段时又要兼容一堆历史包
        if (SecretFormat.needsUpgrade(envelope)) {
            runCatching {
                prefs(context).edit()
                    .putString(name, SecretFormat.wrap(envelope.iv, envelope.cipherText))
                    .apply()
            }
        }
        return plain
    }

    /**
     * 「有没有」和「能不能用」是两件事：密文在但解不开时，界面必须区分出来，
     * 否则会出现「设置页显示已保存、推送却报没凭证」这种自相矛盾。
     */
    fun status(context: Context, name: String): Status {
        if (!prefs(context).contains(name)) return Status.ABSENT
        return if (get(context, name) != null) Status.READABLE else Status.UNREADABLE
    }

    fun remove(context: Context, name: String) {
        prefs(context).edit().remove(name).apply()
    }

    /** 只看密文在不在，不代表能解开；判断可用性请用 [status] */
    fun has(context: Context, name: String): Boolean =
        prefs(context).contains(name)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}