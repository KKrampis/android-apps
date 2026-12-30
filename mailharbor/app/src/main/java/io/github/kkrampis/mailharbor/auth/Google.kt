package io.github.kkrampis.mailharbor.auth

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.kkrampis.mailharbor.data.Settings
import java.security.MessageDigest

object Google {
    /** Read, sort and send mail; manage filters; read and change calendars. */
    val SCOPES = listOf(
        "https://www.googleapis.com/auth/gmail.modify",
        "https://www.googleapis.com/auth/gmail.settings.basic",
        "https://www.googleapis.com/auth/calendar.events",
        "https://www.googleapis.com/auth/calendar.calendarlist.readonly",
    )

    /** The page that makes a single-person project: no review, no weekly sign-in. */
    const val CONSOLE_PERSONAL = "https://console.cloud.google.com/auth/overview/personal"
    const val CONSOLE_GMAIL_API = "https://console.cloud.google.com/apis/library/gmail.googleapis.com"
    const val CONSOLE_CALENDAR_API = "https://console.cloud.google.com/apis/library/calendar-json.googleapis.com"

    /**
     * The fingerprint of the key this very APK was signed with. Google matches it, with the package
     * name, against the Android client in the person's project, so the setup screen shows it.
     */
    @Suppress("DEPRECATION")
    fun signingSha1(context: Context): String = runCatching {
        val pm = context.packageManager
        val signature = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!.apkContentsSigners.first()
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures!!.first()
        }
        MessageDigest.getInstance("SHA-1").digest(signature.toByteArray()).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("")
}

/** Uses whichever sign-in the person set up. */
class Auth(private val settings: Settings, private val play: PlayAuth, private val browser: BrowserAuth) : TokenSource {
    private val current: TokenSource get() = if (settings.useBrowser) browser else play
    override suspend fun token() = current.token()
    override suspend fun invalidate(token: String) = current.invalidate(token)
}
