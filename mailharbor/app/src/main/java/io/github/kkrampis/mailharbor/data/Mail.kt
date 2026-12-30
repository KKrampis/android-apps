package io.github.kkrampis.mailharbor.data

import io.github.kkrampis.mailharbor.mail.MailThread
import io.github.kkrampis.mailharbor.mail.GmailParser
import io.github.kkrampis.mailharbor.mail.Mailbox
import io.github.kkrampis.mailharbor.mail.ThreadSummary
import io.github.kkrampis.mailharbor.net.ApiException
import io.github.kkrampis.mailharbor.net.GmailApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

class Listing(val rows: List<ThreadSummary>, val next: String?)

/** Lists of conversations, filled from the cache where Gmail says nothing changed. */
class Mail(private val gmail: GmailApi, private val cached: (String) -> ThreadSummary?, private val store: (ThreadSummary) -> Unit) {
    private val lanes = Semaphore(6)

    suspend fun list(box: Mailbox, extra: String = "", max: Int = 30, pageToken: String? = null): Listing {
        val page = gmail.threads(listOf(box.query, extra).filter { it.isNotBlank() }.joinToString(" "), box.labelIds, max, pageToken)
        val rows = coroutineScope {
            page.refs.map { ref ->
                async {
                    cached(ref.id)?.takeIf { it.historyId == ref.historyId && ref.historyId.isNotEmpty() }
                        ?: lanes.withPermit { fetch(ref.id) }
                }
            }.awaitAll().filterNotNull()
        }
        return Listing(rows, page.next)
    }

    /** Null when the conversation disappeared between the two calls. */
    private suspend fun fetch(id: String): ThreadSummary? = try {
        gmail.summary(id).also(store)
    } catch (e: ApiException) {
        if (e.code == 404) null else throw e
    }

    /** Unread conversations in a view, counted up to 100. */
    suspend fun unread(box: Mailbox): Int = gmail.threads((box.query + " is:unread").trim(), box.labelIds, 100).refs.size

    companion object {
        fun parseThread(json: String): MailThread = GmailParser.thread(JSONObject(json))
    }
}
