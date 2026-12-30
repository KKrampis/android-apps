package io.github.kkrampis.mailharbor.mail

import java.net.URLDecoder

/** How a sender lets you leave its list, read from the List-Unsubscribe headers (RFC 2369 and 8058). */
sealed interface Unsubscribe {
    /** The app can do it alone with one request. */
    data class OneClick(val url: String) : Unsubscribe
    data class Mail(val to: String, val subject: String, val body: String) : Unsubscribe
    /** Needs the person to finish on a web page. */
    data class Web(val url: String) : Unsubscribe

    companion object {
        fun from(header: String?, oneClick: Boolean): Unsubscribe? {
            if (header.isNullOrBlank()) return null
            val urls = Regex("<([^>]+)>").findAll(header).map { it.groupValues[1].filterNot(Char::isWhitespace) }.toList()
            val https = urls.firstOrNull { it.startsWith("https://", true) }
            if (oneClick && https != null) return OneClick(https)
            urls.firstOrNull { it.startsWith("mailto:", true) }?.let { mailto(it)?.let { m -> return m } }
            return urls.firstOrNull { it.startsWith("https://", true) || it.startsWith("http://", true) }?.let(::Web)
        }

        fun mailto(uri: String): Mail? {
            val rest = uri.substring("mailto:".length)
            val to = decode(rest.substringBefore('?'))
            if (!Addresses.isValid(to)) return null
            val params = rest.substringAfter('?', "").split('&').filter { '=' in it }
                .associate { it.substringBefore('=').lowercase() to decode(it.substringAfter('=')) }
            return Mail(to, params["subject"] ?: "unsubscribe", params["body"] ?: "unsubscribe")
        }

        private fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    }
}
