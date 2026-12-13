package top.yxanm.blogdeck.data.secret

import java.util.Base64

/**
 * Keystore 密文的落盘格式。
 *
 * 单独抽出来是为了能在 JVM 上测：Base64 用 `java.util.Base64`（API 26 起就有），
 * 不碰 `android.util.Base64`，于是解析/兼容/坏数据这些分支不需要真机。
 *
 * 现行格式：`v1:<base64(iv)>:<base64(密文)>`
 * 老格式（T3.6/T3.7 写下的）：`<base64(iv)>:<base64(密文)>`，没有版本前缀，读到就顺手升级。
 */
data class SecretEnvelope(
    val version: Int,
    val iv: ByteArray,
    val cipherText: ByteArray
) {
    // data class 带 ByteArray 必须自己写 equals/hashCode，否则比较的是引用
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SecretEnvelope) return false
        return version == other.version && iv.contentEquals(other.iv) && cipherText.contentEquals(other.cipherText)
    }

    override fun hashCode(): Int =
        (version * 31 + iv.contentHashCode()) * 31 + cipherText.contentHashCode()
}

object SecretFormat {

    const val VERSION = 1
    private const val SEPARATOR = ":"

    fun wrap(iv: ByteArray, cipherText: ByteArray): String {
        val enc = Base64.getEncoder()
        return "v$VERSION" + SEPARATOR +
            enc.encodeToString(iv) + SEPARATOR +
            enc.encodeToString(cipherText)
    }

    /** 解析失败返回 null（坏数据、被截断、混进别的格式），调用方按「读不出来」处理 */
    fun parse(payload: String): SecretEnvelope? {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(SEPARATOR)
        val version: Int
        val ivPart: String
        val dataPart: String
        when (parts.size) {
            3 -> {
                val head = parts[0]
                if (!head.startsWith("v")) return null
                version = head.drop(1).toIntOrNull() ?: return null
                if (version != VERSION) return null
                ivPart = parts[1]
                dataPart = parts[2]
            }
            2 -> {
                // 老格式：没有版本号，按 v0 读懂后再升级成 v1
                version = 0
                ivPart = parts[0]
                dataPart = parts[1]
            }
            else -> return null
        }
        val iv = decode(ivPart) ?: return null
        val data = decode(dataPart) ?: return null
        if (iv.isEmpty() || data.isEmpty()) return null
        return SecretEnvelope(version, iv, data)
    }

    /** 老格式才需要回写升级 */
    fun needsUpgrade(envelope: SecretEnvelope): Boolean = envelope.version < VERSION

    private fun decode(text: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(text) }.getOrNull()
}