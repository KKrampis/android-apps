package io.github.kkrampis.mailharbor.net

import io.github.kkrampis.mailharbor.auth.TokenSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpResult(val code: Int, val body: String)

/** Sends one request to Google. The demo mailbox answers instead when it is on. */
fun interface Transport {
    suspend fun send(method: String, url: String, body: ByteArray?, contentType: String): HttpResult
}

class ApiException(val code: Int, val reason: String, message: String) : IOException(message)

object Http {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    suspend fun execute(request: Request, client: OkHttpClient = this.client): HttpResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use { HttpResult(it.code, it.body?.string().orEmpty()) } }
                if (cont.isActive) result.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
            }
        })
    }

    fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun url(base: String, vararg params: Pair<String, String?>): String {
        val q = params.filter { it.second != null }.joinToString("&") { "${it.first}=${encode(it.second!!)}" }
        return if (q.isEmpty()) base else "$base?$q"
    }
}

/** Adds the access token, and asks for a new one once when Google says it is no longer good. */
class GoogleTransport(private val tokens: TokenSource) : Transport {
    override suspend fun send(method: String, url: String, body: ByteArray?, contentType: String): HttpResult {
        var token = tokens.token()
        var result = once(method, url, body, contentType, token)
        if (result.code == 401) {
            tokens.invalidate(token)
            token = tokens.token()
            result = once(method, url, body, contentType, token)
        }
        return result
    }

    private suspend fun once(method: String, url: String, body: ByteArray?, contentType: String, token: String): HttpResult {
        val payload = body?.toRequestBody(contentType.toMediaType())
            ?: if (method in setOf("POST", "PUT", "PATCH")) ByteArray(0).toRequestBody() else null
        return Http.execute(Request.Builder().url(url).header("Authorization", "Bearer $token").method(method, payload).build())
    }
}

/** JSON calls with retries when Google asks to slow down, and errors a person can act on. */
class GoogleApi(private val transport: Transport, private val pause: suspend (Long) -> Unit = { delay(it) }) {
    suspend fun call(method: String, url: String, json: JSONObject? = null): JSONObject =
        raw(method, url, json?.toString()?.toByteArray(), "application/json; charset=utf-8")

    suspend fun raw(method: String, url: String, body: ByteArray?, contentType: String): JSONObject {
        var attempt = 0
        while (true) {
            val r = transport.send(method, url, body, contentType)
            if (r.code in 200..299) return if (r.body.isBlank()) JSONObject() else JSONObject(r.body)
            val error = parseError(r)
            val slowDown = r.code == 429 || (r.code == 403 && error.reason.contains("rateLimitExceeded", true))
            // A server error may have come after the work was done, so only reads are repeated then.
            val again = slowDown || (r.code in 500..599 && method == "GET")
            if (!again || attempt >= 4) throw error
            pause((500L shl attempt) + (0..400).random())
            attempt++
        }
    }

    companion object {
        fun parseError(r: HttpResult): ApiException {
            val e = runCatching { JSONObject(r.body).optJSONObject("error") }.getOrNull()
            val reason = e?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
                .ifEmpty { e?.optJSONArray("details")?.optJSONObject(0)?.optString("reason").orEmpty() }
            val said = e?.optString("message").orEmpty()
            val message = when {
                r.code == 401 -> "Google did not accept the sign-in. Sign in again."
                r.code == 403 && (reason == "accessNotConfigured" || reason == "SERVICE_DISABLED" || said.contains("has not been used in project")) ->
                    "The ${if (said.contains("alendar")) "Google Calendar" else "Gmail"} API is not turned on in your Google Cloud project. Turn it on, wait a minute and try again."
                r.code == 403 && (reason == "insufficientPermissions" || said.contains("insufficient", true)) ->
                    "MailHarbor was not given this permission. Sign in again and tick every box."
                r.code == 429 || reason.contains("ateLimitExceeded") -> "Google asked the app to slow down. Try again in a minute."
                r.code == 404 -> "This no longer exists on Google."
                r.code >= 500 -> "Google had a problem (${r.code}). Try again."
                else -> said.ifEmpty { "Google answered with error ${r.code}." }
            }
            return ApiException(r.code, reason, message)
        }
    }
}
