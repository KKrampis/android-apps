package io.github.kkrampis.mailharbor.data

import android.content.Context
import io.github.kkrampis.mailharbor.auth.Auth
import io.github.kkrampis.mailharbor.auth.BrowserAuth
import io.github.kkrampis.mailharbor.auth.PlayAuth
import io.github.kkrampis.mailharbor.net.CalendarApi
import io.github.kkrampis.mailharbor.net.DemoTransport
import io.github.kkrampis.mailharbor.net.GmailApi
import io.github.kkrampis.mailharbor.net.GoogleApi
import io.github.kkrampis.mailharbor.net.GoogleTransport
import io.github.kkrampis.mailharbor.net.Transport

/** The app's shared objects, for screens and background work alike. */
class Graph private constructor(context: Context) {
    val settings = Settings(context)
    val cache = Cache(context)
    val playAuth = PlayAuth(context, settings)
    val browserAuth = BrowserAuth(SecureStore(context))
    val auth = Auth(settings, playAuth, browserAuth)

    private val google = GoogleTransport(auth)
    private var demo: DemoTransport? = null
    private val api = GoogleApi(Transport { method, url, body, type ->
        val t = if (settings.demo) synchronized(this) { demo ?: DemoTransport().also { demo = it } } else google
        t.send(method, url, body, type)
    })
    val gmail = GmailApi(api)
    val calendar = CalendarApi(api)
    val mail = Mail(gmail, cache::summary, cache::put)

    fun signOut() {
        playAuth.forget()
        browserAuth.forget()
        settings.signOut()
        cache.clear()
        demo = null
    }

    companion object {
        @Volatile private var instance: Graph? = null
        fun get(context: Context): Graph = instance ?: synchronized(this) {
            instance ?: Graph(context.applicationContext).also { instance = it }
        }
    }
}
