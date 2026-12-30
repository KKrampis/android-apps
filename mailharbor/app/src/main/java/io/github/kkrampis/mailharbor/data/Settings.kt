package io.github.kkrampis.mailharbor.data

import android.content.Context
import io.github.kkrampis.mailharbor.mail.Labels

/** Plain settings. Nothing secret goes here. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun bool(key: String, value: Boolean) = p.edit().putBoolean(key, value).apply()
    private fun set(key: String, value: Set<String>) = p.edit().putStringSet(key, value).apply()
    private fun text(key: String, value: String) = p.edit().putString(key, value).apply()

    var email: String get() = p.getString("email", "").orEmpty(); set(v) = text("email", v)
    var demo: Boolean get() = p.getBoolean("demo", false); set(v) = bool("demo", v)
    var useBrowser: Boolean get() = p.getBoolean("browser", false); set(v) = bool("browser", v)
    var signature: String get() = p.getString("signature", "").orEmpty(); set(v) = text("signature", v)
    var undoSeconds: Int get() = p.getInt("undo", 10); set(v) = p.edit().putInt("undo", v).apply()
    var alwaysImages: Boolean get() = p.getBoolean("images", false); set(v) = bool("images", v)
    var trustedSenders: Set<String> get() = p.getStringSet("trusted", emptySet())!!.toSet(); set(v) = set("trusted", v)
    var swipeRight: SwipeAction get() = swipe("swipeRight", SwipeAction.ARCHIVE); set(v) = text("swipeRight", v.name)
    var swipeLeft: SwipeAction get() = swipe("swipeLeft", SwipeAction.TRASH); set(v) = text("swipeLeft", v.name)

    /** Which tabs may notify. Primary only by default, so promotions stay quiet. */
    var notifyCategories: Set<String> get() = p.getStringSet("notify", setOf(Labels.PERSONAL))!!.toSet(); set(v) = set("notify", v)
    var notified: Set<String> get() = p.getStringSet("notified", emptySet())!!.toSet(); set(v) = set("notified", v)
    var primed: Boolean get() = p.getBoolean("primed", false); set(v) = bool("primed", v)
    var askedNotifications: Boolean get() = p.getBoolean("askedNotifications", false); set(v) = bool("askedNotifications", v)
    var hiddenCalendars: Set<String> get() = p.getStringSet("hiddenCalendars", emptySet())!!.toSet(); set(v) = set("hiddenCalendars", v)
    var shownCalendars: Set<String> get() = p.getStringSet("shownCalendars", emptySet())!!.toSet(); set(v) = set("shownCalendars", v)
    var recentSearches: List<String>
        get() = p.getString("recent", "").orEmpty().split('\n').filter { it.isNotEmpty() }
        set(v) = text("recent", v.take(10).joinToString("\n") { it.replace('\n', ' ') })

    val signedIn get() = email.isNotEmpty()

    private fun swipe(key: String, default: SwipeAction) = SwipeAction.entries.firstOrNull { it.name == p.getString(key, null) } ?: default

    /** Forgets the account but keeps preferences such as the signature. */
    fun signOut() = p.edit().remove("email").remove("demo").remove("notified").remove("primed").remove("recent")
        .remove("hiddenCalendars").remove("shownCalendars").remove("trusted").apply()
}

enum class SwipeAction(val title: String) {
    ARCHIVE("Archive"), TRASH("Move to trash"), READ("Mark read or unread"), STAR("Star"), NONE("Nothing")
}
