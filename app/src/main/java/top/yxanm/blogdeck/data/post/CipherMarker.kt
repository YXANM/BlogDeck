package top.yxanm.blogdeck.data.post

/**
 * 密文产物的标记行。
 *
 * 构建脚本 `scripts/encrypt-posts.js` 输出的密文正文第一行固定是
 * `<!-- ENCRYPTED -->` 或 `<!-- ENCRYPTED:<16 位十六进制> -->`（后者是明文指纹，
 * 用来判断「这份明文有没有变过」，指纹一致就复用旧密文，避免每次构建都把
 * 所有加密文章改成新的随机密文）。
 *
 * 历史文章是没指纹的老格式，所以判定必须两种都认；只认老格式会让新密文被判成
 * 「正文缺标记」，页面那边也会把 base64 当正文渲染。
 */
object CipherMarker {

    /** 任何密文正文都以它开头，`build.sh` 回写真源时也按这个前缀筛选。 */
    const val PREFIX = "<!-- ENCRYPTED"

    /** 标记必须独占一行：后面只能是空白或换行，避免正文里随便提到它也判成密文。 */
    private val FULL = Regex("^<!-- ENCRYPTED(:[0-9a-f]{16})? -->[ \\t]*(\\r?\\n|$)")

    /** 正文（去掉首部空白后）是否以密文标记开头。 */
    fun isCipherBody(body: String): Boolean = FULL.containsMatchIn(body.trimStart())

    /** 从正文里剥掉标记行，返回纯密文（没有标记时原样返回）。 */
    fun stripMarker(body: String): String {
        val trimmed = body.trimStart()
        val m = FULL.find(trimmed) ?: return body
        return trimmed.substring(m.range.last + 1).trimStart()
    }
}