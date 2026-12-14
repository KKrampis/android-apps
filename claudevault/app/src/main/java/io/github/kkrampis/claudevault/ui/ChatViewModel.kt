package io.github.kkrampis.claudevault.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kkrampis.claudevault.ai.ClaudeApi
import io.github.kkrampis.claudevault.ai.TermuxBridge
import io.github.kkrampis.claudevault.data.ChatStore
import io.github.kkrampis.claudevault.data.Settings
import io.github.kkrampis.claudevault.model.Archive
import io.github.kkrampis.claudevault.model.Backend
import io.github.kkrampis.claudevault.model.Chat
import io.github.kkrampis.claudevault.model.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

data class SettingsState(
    val backend: Backend,
    val model: String,
    val apiKey: String,
)

enum class StatusKind { Info, Ok, Error }
data class Status(val kind: StatusKind, val text: String)

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val store = ChatStore(app)
    private val api = ClaudeApi()

    private val _archive = MutableStateFlow(store.load())
    val archive: StateFlow<Archive> = _archive.asStateFlow()

    private val _currentId = MutableStateFlow<String?>(null)
    val currentId: StateFlow<String?> = _currentId.asStateFlow()

    private val _asking = MutableStateFlow<String?>(null)
    val asking: StateFlow<String?> = _asking.asStateFlow()

    private val _settings = MutableStateFlow(readSettings())
    val settingsState: StateFlow<SettingsState> = _settings.asStateFlow()

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()

    fun clearStatus() { _status.value = null }

    private fun say(kind: StatusKind, text: String) { _status.value = Status(kind, text) }

    private fun readSettings() = SettingsState(settings.backend, settings.model, settings.apiKey)

    private fun find(id: String?) = id?.let { i -> _archive.value.chats.firstOrNull { it.id == i } }

    private fun edit(transform: (Archive) -> Archive) {
        _archive.update(transform)
        val snapshot = _archive.value
        viewModelScope.launch(Dispatchers.IO) { store.save(snapshot) }
    }

    fun newChat() { _currentId.value = null }

    fun open(id: String) { _currentId.value = id }

    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || _asking.value != null) return
        val current = find(_currentId.value)
        _asking.value = q
        viewModelScope.launch {
            try {
                val turn = when (settings.backend) {
                    Backend.Api -> {
                        if (settings.apiKey.isBlank()) throw Exception("Add your Anthropic API key in Settings.")
                        api.ask(settings.apiKey, settings.model, current?.turns.orEmpty(), q)
                    }
                    Backend.Termux -> TermuxBridge.ask(getApplication(), current?.turns.orEmpty(), q)
                }
                val now = Instant.now().toString()
                val existing = find(current?.id)
                val chat = if (existing != null) {
                    existing.copy(turns = existing.turns + turn, updatedAt = now)
                } else {
                    Chat(title = q.take(80), turns = listOf(turn), createdAt = now)
                }
                edit { it.upsert(chat) }
                _currentId.value = chat.id
            } catch (e: Exception) {
                say(StatusKind.Error, e.message ?: "Request failed")
            } finally {
                _asking.value = null
            }
        }
    }

    fun toggleStar(id: String) {
        val c = find(id) ?: return
        edit { it.upsert(c.copy(starred = !c.starred, updatedAt = Instant.now().toString())) }
    }

    fun delete(id: String) {
        if (_currentId.value == id) _currentId.value = null
        edit { it.remove(id) }
        say(StatusKind.Info, "Chat deleted")
    }

    // ── Settings ─────────────────────────────────────────────────

    fun saveApiSettings(apiKey: String, model: String) {
        settings.apiKey = apiKey
        settings.model = model
        _settings.value = readSettings()
        say(StatusKind.Ok, if (apiKey.isBlank()) "API key removed" else "Settings saved")
    }

    fun setBackend(b: Backend) {
        settings.backend = b
        _settings.value = readSettings()
    }
}
