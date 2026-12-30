package io.github.kkrampis.mailharbor.mail

object Html {
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0", "copy" to "©", "reg" to "®",
        "ndash" to "–", "mdash" to "—", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "bull" to "•", "euro" to "€", "pound" to "£", "trade" to "™", "zwnj" to "", "zwj" to "", "shy" to "",
    )
    private val ENTITY = Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z]+);""")

    fun unescape(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        val code = when {
            e.startsWith("#x", true) -> e.substring(2).toIntOrNull(16)
            e.startsWith("#") -> e.substring(1).toIntOrNull()
            else -> return@replace NAMED[e] ?: m.value
        }
        if (code == null || !Character.isValidCodePoint(code)) m.value else String(Character.toChars(code))
    }

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val DROP = Regex("""(?is)<(script|style|head|title)\b.*?</\1\s*>""")

    fun toText(html: String): String {
        var s = html.replace(Regex("(?s)<!--.*?-->"), "")
        s = DROP.replace(s, "")
        s = s.replace(Regex("\\s+"), " ")
        s = s.replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|tr|h[1-6]|table|ul|ol|blockquote)\\s*>"), "\n")
            .replace(Regex("(?i)<li\\b[^>]*>"), "\n• ")
            .replace(Regex("(?i)</t[dh]\\s*>"), " ")
        s = unescape(s.replace(Regex("<[^>]*>"), "")).replace('\u00A0', ' ')
        return s.lines().joinToString("\n") { it.trim() }.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /** The inside of <body>, without scripts, so an original can be quoted in a reply. */
    fun bodyOf(html: String): String {
        val s = html.replace(Regex("(?is)<script\\b.*?</script\\s*>"), "").replace(Regex("(?i)<script\\b[^>]*>"), "")
        val m = Regex("(?is)<body\\b[^>]*>(.*?)(</body\\s*>|\\z)").find(s)
        return (m?.groupValues?.get(1) ?: s.replace(Regex("(?is)<head\\b.*?</head\\s*>"), "")
            .replace(Regex("(?i)<!doctype[^>]*>|</?html\\b[^>]*>"), "")).trim()
    }

    private val REMOTE = Regex("""(?i)(\b(?:src|background|srcset|poster)\s*=\s*["']?\s*(?:https?:)?//|url\(\s*["']?\s*(?:https?:)?//)""")

    fun hasRemoteContent(html: String) = REMOTE.containsMatchIn(html)

    /**
     * A page for the WebView. The content security policy allows no scripts, frames or forms, and
     * remote images only when [images] is on; the WebView's own network switch is the second lock.
     */
    fun page(html: String, images: Boolean): String {
        val img = if (images) "img-src data: https: http:; font-src https: data:; style-src 'unsafe-inline' https:" else "img-src data:; style-src 'unsafe-inline'"
        val head = """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; $img">""" +
            """<meta name="viewport" content="width=device-width, initial-scale=1"><meta name="referrer" content="no-referrer">""" +
            "<style>body{margin:12px;word-wrap:break-word;overflow-wrap:break-word;font-family:sans-serif}" +
            "img{max-width:100%;height:auto}pre{white-space:pre-wrap}table{max-width:100%}" +
            "blockquote{margin:8px 0 8px 4px;padding-left:10px;border-left:2px solid #bbb}" +
            // Blocked images would leave large empty frames; only their descriptions stay.
            (if (images) "" else "img:not([src^='data:']):not([alt]),img[alt='']:not([src^='data:']){display:none!important}img:not([src^='data:']){max-height:3em}") + "</style>"
        val tag = Regex("(?i)<head(\\s[^>]*)?>").find(html)
        return if (tag != null) html.substring(0, tag.range.last + 1) + head + html.substring(tag.range.last + 1)
        else "<html><head>$head</head><body>$html</body></html>"
    }
}
