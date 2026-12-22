package pt.iptvplayer

data class Channel(
    val name: String,
    val url: String,
    val logo: String?,
    val group: String?
)

object M3uParser {
    private val logoRe = Regex("""tvg-logo="([^"]*)"""")
    private val groupRe = Regex("""group-title="([^"]*)"""")

    fun parse(text: String): List<Channel> {
        val result = mutableListOf<Channel>()
        var name: String? = null
        var logo: String? = null
        var group: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> {}
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    name = line.substringAfterLast(',', "").trim().ifEmpty { "Canal" }
                    logo = logoRe.find(line)?.groupValues?.get(1)?.ifBlank { null }
                    group = groupRe.find(line)?.groupValues?.get(1)?.ifBlank { null }
                }
                line.startsWith("#") -> {}
                else -> {
                    result += Channel(name ?: line, line, logo, group)
                    name = null; logo = null; group = null
                }
            }
        }
        return result
    }
}
