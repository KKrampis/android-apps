package io.github.kkrampis.mailharbor.auth

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import io.github.kkrampis.mailharbor.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Sign-in through Google Play services. Play services keeps the long-lived grant and hands the app
 * one-hour access tokens, so no password, client secret or refresh token is ever stored here.
 */
class PlayAuth(private val context: Context, private val settings: Settings) : TokenSource {
    private val lock = Mutex()
    private var token: String? = null
    private var tokenAt = 0L

    override suspend fun token(): String = lock.withLock {
        token?.takeIf { System.currentTimeMillis() - tokenAt < 45 * 60_000 }?.let { return@withLock it }
        remember(authorize())
    }

    override suspend fun invalidate(token: String) = lock.withLock {
        if (this.token == token) this.token = null
        withContext(Dispatchers.IO) { runCatching { GoogleAuthUtil.clearToken(context, token) } }
        Unit
    }

    fun forget() { token = null }

    private suspend fun authorize(): AuthorizationResult {
        val request = AuthorizationRequest.builder().setRequestedScopes(Google.SCOPES.map(::Scope))
        if (settings.email.isNotEmpty() && !settings.demo) request.setAccount(Account(settings.email, "com.google"))
        return suspendCancellableCoroutine { cont ->
            Identity.getAuthorizationClient(context).authorize(request.build())
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(explain(it)) }
                .addOnCanceledListener { cont.cancel() }
        }
    }

    private fun remember(result: AuthorizationResult): String {
        if (result.hasResolution()) throw NeedsSignIn(result.pendingIntent)
        val t = result.accessToken ?: throw NeedsSignIn()
        token = t
        tokenAt = System.currentTimeMillis()
        return t
    }

    /** Takes what Google's consent screen sent back. */
    fun finish(data: Intent?) {
        try {
            remember(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
        } catch (e: ApiException) {
            throw explain(e)
        }
    }

    private fun explain(e: Exception): Exception = when ((e as? ApiException)?.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR -> IOException("Google does not know this app yet. Check that the Android client in your Google Cloud project has the package name and SHA-1 shown in the setup steps, then wait a few minutes.")
        CommonStatusCodes.CANCELED -> IOException("Sign-in was cancelled.")
        CommonStatusCodes.NETWORK_ERROR -> IOException("No connection to Google.")
        CommonStatusCodes.API_NOT_CONNECTED -> IOException("Google Play services is missing or out of date on this phone. Use browser sign-in instead.")
        null -> e
        else -> IOException("Google sign-in failed: ${e.message}")
    }
}
