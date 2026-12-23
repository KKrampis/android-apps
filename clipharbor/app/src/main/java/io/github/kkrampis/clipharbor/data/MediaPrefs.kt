package io.github.kkrampis.clipharbor.data

import android.content.Context

/** Playback and download preferences, stored on the phone. */
class MediaPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("media_prefs", Context.MODE_PRIVATE)

    /** Audio first: videos start as sound only and downloads preselect audio. On by default. */
    var preferAudio: Boolean
        get() = prefs.getBoolean(KEY_PREFER_AUDIO, true)
        set(value) = prefs.edit().putBoolean(KEY_PREFER_AUDIO, value).apply()

    private companion object {
        const val KEY_PREFER_AUDIO = "prefer_audio"
    }
}
