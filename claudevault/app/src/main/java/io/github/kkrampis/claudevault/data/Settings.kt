package io.github.kkrampis.claudevault.data

import android.content.Context
import io.github.kkrampis.claudevault.model.Backend

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val secure = SecureStore(context)

    var backend: Backend
        get() = prefs.getString("backend", null)?.let(Backend::from) ?: Backend.Termux
        set(v) = prefs.edit().putString("backend", v.id).apply()

    var model: String
        get() = prefs.getString("model", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL
        set(v) = prefs.edit().putString("model", v.trim()).apply()

    var apiKey: String
        get() = secure.get("apiKey").orEmpty()
        set(v) = secure.put("apiKey", v.trim())

    companion object {
        const val DEFAULT_MODEL = "claude-sonnet-5-5"
    }
}
