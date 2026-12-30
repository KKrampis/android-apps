package io.github.kkrampis.mailharbor.auth

import android.app.PendingIntent
import java.io.IOException

interface TokenSource {
    /** A working access token, or [NeedsSignIn] when only the person can continue. */
    suspend fun token(): String
    suspend fun invalidate(token: String)
}

/** Google wants the person to choose an account or agree again. [consent] opens its screen, when there is one. */
class NeedsSignIn(val consent: PendingIntent? = null, message: String = "Sign in with Google to continue.") : IOException(message)
