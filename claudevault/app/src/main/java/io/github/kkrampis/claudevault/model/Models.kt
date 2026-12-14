package io.github.kkrampis.claudevault.model

import java.time.Instant
import java.util.UUID

/** Which backend answered a turn. */
enum class Backend(val id: String, val label: String) {
    /** Calls the Anthropic REST API directly with the user's API key. */
    Api("api", "API"),
    /** Runs ask_claude.sh in Termux via RunCommandService — no API key needed if on Pro/Max plan. */
    Termux("termux", "Termux");

    companion object {
        fun from(id: String?) = entries.firstOrNull { it.id == id } ?: Api
    }
}

/** One question and Claude's answer. */
data class Turn(
    val question: String,
    val answer: String,
    val backend: Backend = Backend.Api,
    val model: String = "",
    val at: String = Instant.now().toString(),
)

/** A saved conversation: the first question becomes the title; follow-ups are added as more turns. */
data class Chat(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val turns: List<Turn> = emptyList(),
    val starred: Boolean = false,
    val createdAt: String = Instant.now().toString(),
    val updatedAt: String = createdAt,
) {
    val lastAnswer: String get() = turns.lastOrNull()?.answer.orEmpty()
}

/** Everything saved on disk. */
data class Archive(
    val chats: List<Chat> = emptyList(),
) {
    fun sorted() = copy(chats = chats.sortedByDescending { it.updatedAt })

    fun upsert(chat: Chat) = copy(
        chats = listOf(chat) + chats.filterNot { it.id == chat.id },
    ).sorted()

    fun remove(id: String) = copy(chats = chats.filterNot { it.id == id })
}
