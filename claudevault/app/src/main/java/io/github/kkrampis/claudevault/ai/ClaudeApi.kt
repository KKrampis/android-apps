package io.github.kkrampis.claudevault.ai

import io.github.kkrampis.claudevault.model.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Calls the Anthropic Messages API directly with OkHttp.
 * Full conversation history is sent every turn so Claude has context.
 * This mirrors the curl approach in ask_claude.sh but as a native HTTP call.
 */
class ClaudeApi(private val client: OkHttpClient = defaultClient) {

    class ClaudeException(message: String) : Exception(message)

    suspend fun ask(apiKey: String, model: String, history: List<Turn>, question: String): Turn =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) throw ClaudeException("Add your Anthropic API key in Settings.")

            val messages = JSONArray()
            history.forEach { t ->
                messages.put(message("user", t.question))
                messages.put(message("assistant", t.answer))
            }
            messages.put(message("user", question))

            val body = JSONObject()
                .put("model", model.trim().ifBlank { DEFAULT_MODEL })
                .put("max_tokens", 8192)
                .put("messages", messages)

            val request = Request.Builder()
                .url("$BASE/messages")
                .header("x-api-key", apiKey.trim())
                .header("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val msg = runCatching {
                        JSONObject(text).optJSONObject("error")?.optString("message")
                    }.getOrNull()
                    throw ClaudeException("Claude API ${res.code}: ${msg ?: text.take(300)}")
                }
                parse(JSONObject(text), question, model)
            }
        }

    companion object {
        const val BASE = "https://api.anthropic.com/v1"
        const val DEFAULT_MODEL = "claude-sonnet-5-5"

        private val defaultClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()

        private fun message(role: String, text: String) = JSONObject()
            .put("role", role)
            .put("content", text)

        fun parse(json: JSONObject, question: String, model: String): Turn {
            val content = json.optJSONArray("content")
            val answer = (0 until (content?.length() ?: 0))
                .mapNotNull { content?.optJSONObject(it)?.takeIf { o -> o.optString("type") == "text" }?.optString("text") }
                .joinToString("")
            if (answer.isBlank()) throw ClaudeException("Claude returned no text.")
            return Turn(
                question = question,
                answer = answer.trim(),
                model = json.optString("model").ifBlank { model },
            )
        }
    }
}
