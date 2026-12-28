package com.xmgo.music.data.lx

/** 脚本头部注解（落雪生态约定：`@name` / `@description` / …）。 */
data class LxScriptMetadata(
    val name: String,
    val description: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = ""
)

/**
 * 脚本头解析。
 *
 * 落雪音源脚本在文件头用 `/** @name xxx @description ... */` 形式声明元信息，
 * 也有写成 `// @name xxx` 的。这里按宽松规则扫描，取到就用，取不到就报错（避免导入垃圾文件）。
 */
internal object LxScriptHeaders {
    private val fields = listOf("name", "description", "version", "author", "homepage")

    fun parse(script: String): LxScriptMetadata {
        require(script.isNotBlank()) { "脚本内容为空" }
        require(script.toByteArray(Charsets.UTF_8).size <= MAX_LX_SCRIPT_BYTES) { "脚本超过 2 MB，无法导入" }
        val header = script.take(16_384)
        val values = fields.associateWith { field ->
            Regex("""(?im)^\s*(?:/\*+|\*/?|//)?\s*@$field\s+([^\r\n*]+)""")
                .find(header)?.groupValues?.get(1)?.trim().orEmpty()
        }
        val name = values["name"].orEmpty().clean(120)
        require(name.isNotBlank()) { "缺少 @name，不是有效的落雪自定义音源脚本" }
        return LxScriptMetadata(
            name = name,
            description = values["description"].orEmpty().clean(500),
            version = values["version"].orEmpty().clean(60),
            author = values["author"].orEmpty().clean(120),
            homepage = values["homepage"].orEmpty().clean(2048)
        )
    }

    private fun String.clean(maxLength: Int): String = trim()
        .filterNot { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' }
        .take(maxLength)
}
