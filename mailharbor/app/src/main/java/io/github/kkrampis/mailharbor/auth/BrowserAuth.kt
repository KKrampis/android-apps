package io.github.kkrampis.mailharbor.auth

import io.github.kkrampis.mailharbor.data.SecureStore
import io.github.kkrampis.mailharbor.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Sign-in through the phone's browser with the person's own "Desktop app" client, for phones without
 * Google Play services. Google sends the browser back to a one-time address on the phone itself.
 * The refresh token is kept encrypted with a key from the Android Keystore.
 */
class BrowserAuth(private val store: SecureStore) : TokenSource {
    private val lock = Mutex()
    private var token: String? = null
    private var expires = 0L

    val signedIn: Boolean get() = store.get(REFRESH) != null
    val clientId: String get() = store.get(CLIENT_ID).orEmpty()
    val clientSecret: String get() = store.get(CLIENT_SECRET).orEmpty()

    override suspend fun token(): String = lock.withLock {
        token?.takeIf { System.currentTimeMillis() < expires }?.let { return@withLock it }
        val refresh = store.get(REFRESH) ?: throw NeedsSignIn()
        val r = post(
            "https://oauth2.googleapis.com/token",
            "client_id" to clientId, "client_secret" to clientSecret,
            "refresh_token" to refresh, "grant_type" to "refresh_token",
        )
        if (r.optString("error") == "invalid_grant") {
            store.put(REFRESH, null)
            throw NeedsSignIn()
        }
        keep(r)
    }

    override suspend fun invalidate(token: String) = lock.withLock { if (this.token == token) this.token = null }

    fun forget() {
        token = null
        store.put(REFRESH, null)
    }

    private fun keep(r: JSONObject): String {
        val t = r.optString("access_token").ifEmpty { throw IOException("Google refused the sign-in: " + r.optString("error_description").ifEmpty { r.optString("error", "no reason given") }) }
        token = t
        expires = System.currentTimeMillis() + (r.optLong("expires_in", 3600) - 120) * 1000
        r.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { store.put(REFRESH, it) }
        return t
    }

    /** Opens Google in the browser and waits up to five minutes for it to come back. */
    suspend fun signIn(clientId: String, clientSecret: String, open: (String) -> Unit) {
        val verifier = random(64)
        val state = random(24)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        withContext(Dispatchers.IO) {
            ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
                val redirect = "http://127.0.0.1:${server.localPort}"
                val url = Http.url(
                    "https://accounts.google.com/o/oauth2/v2/auth",
                    "client_id" to clientId, "redirect_uri" to redirect, "response_type" to "code",
                    "scope" to Google.SCOPES.joinToString(" "), "code_challenge" to challenge, "code_challenge_method" to "S256",
                    "state" to state, "access_type" to "offline", "prompt" to "consent",
                )
                withContext(Dispatchers.Main) { open(url) }
                val answer = waitForAnswer(server, state)
                answer["error"]?.let { throw IOException(if (it == "access_denied") "Sign-in was cancelled." else "Google refused the sign-in: $it") }
                val r = post(
                    "https://oauth2.googleapis.com/token",
                    "client_id" to clientId, "client_secret" to clientSecret, "code" to answer["code"].orEmpty(),
                    "code_verifier" to verifier, "grant_type" to "authorization_code", "redirect_uri" to redirect,
                )
                store.put(CLIENT_ID, clientId)
                store.put(CLIENT_SECRET, clientSecret)
                keep(r)
                if (!signedIn) throw IOException("Google did not grant lasting access. Try again.")
            }
        }
    }

    private fun waitForAnswer(server: ServerSocket, state: String): Map<String, String> {
        val deadline = System.currentTimeMillis() + 5 * 60_000
        while (System.currentTimeMillis() < deadline) {
            server.soTimeout = (deadline - System.currentTimeMillis()).coerceAtLeast(1).toInt()
            val socket = try { server.accept() } catch (e: SocketTimeoutException) { break }
            val found = runCatching {
                socket.use { s ->
                    s.soTimeout = 5000
                    val path = s.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrElse(1) { "" }
                    val params = path.substringAfter('?', "").split('&').filter { '=' in it }
                        .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                    // Browsers also ask for an icon, and other apps could knock: only the right state counts.
                    val ours = params["state"] == state && ("code" in params || "error" in params)
                    val page = if (ours) PAGE else ""
                    val head = "HTTP/1.1 ${if (ours) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${page.toByteArray().size}\r\nConnection: close\r\n\r\n"
                    s.getOutputStream().apply { write((head + page).toByteArray()); flush() }
                    params.takeIf { ours }
                }
            }.getOrNull()
            if (found != null) return found
        }
        throw IOException("The browser did not come back from Google in time. Try again.")
    }

    private suspend fun post(url: String, vararg form: Pair<String, String>): JSONObject {
        val body = FormBody.Builder().apply { form.forEach { add(it.first, it.second) } }.build()
        val r = Http.execute(Request.Builder().url(url).post(body).build())
        if (r.code >= 500) throw IOException("Google had a problem (${r.code}). Try again.")
        return runCatching { JSONObject(r.body) }.getOrElse { throw IOException("Google sent an answer the app could not read.") }
    }

    private fun random(n: Int): String = ByteArray(n).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    private companion object {
        const val REFRESH = "refresh_token"
        const val CLIENT_ID = "client_id"
        const val CLIENT_SECRET = "client_secret"
        const val PAGE = """<!doctype html><meta name="viewport" content="width=device-width"><title>MailHarbor</title>
<body style="font-family:sans-serif;text-align:center;padding:48px 24px"><h2>You are signed in</h2>
<p><a href="mailharbor://signed-in" style="display:inline-block;padding:14px 28px;background:#1a73e8;color:#fff;border-radius:24px;text-decoration:none">Return to MailHarbor</a></p>"""
    }
}
