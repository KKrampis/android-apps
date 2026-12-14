package io.github.kkrampis.claudevault.ai

import android.content.Context
import android.content.Intent
import android.os.Environment
import io.github.kkrampis.claudevault.model.Backend
import io.github.kkrampis.claudevault.model.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Calls Claude by running ask_claude.sh inside Termux via RunCommandService.
 *
 * Strategy (mirrors ctk/llm/claude_code.py's subprocess approach):
 *   1. Inject prior conversation turns into the prompt text so Claude sees full context.
 *   2. Fire a Termux RunCommandService intent to execute ~/.termux/tasker/ask_claude.sh.
 *   3. The script calls the Anthropic API via curl and writes the reply to /sdcard/claude_response.txt.
 *   4. Poll the file until it changes (up to 60 s), then read the reply.
 *
 * Requirements on the phone:
 *   • Termux installed (debug/F-Droid build)
 *   • ~/.termux/termux.properties: allow-external-apps=true
 *   • ~/.termux/tasker/ask_claude.sh: the script from our earlier session
 *   • ~/.config/anthropic.key: the Anthropic API key
 *
 * com.termux.permission.RUN_COMMAND must be declared in AndroidManifest.xml.
 */
object TermuxBridge {

    class TermuxException(message: String) : Exception(message)

    private val RESPONSE_FILE = File(Environment.getExternalStorageDirectory(), "claude_response.txt")
    private const val SCRIPT_PATH = "/data/data/com.termux/files/home/.termux/tasker/ask_claude.sh"
    private const val WORK_DIR = "/data/data/com.termux/files/home"

    suspend fun ask(context: Context, history: List<Turn>, question: String): Turn =
        withContext(Dispatchers.IO) {
            val prompt = buildPrompt(history, question)

            // Note the modification time before triggering the script.
            val beforeMs = RESPONSE_FILE.lastModified()

            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", SCRIPT_PATH)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf(prompt))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", WORK_DIR)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            }
            context.startForegroundService(intent)

            // Poll until the file is updated or 60 s elapses.
            val deadline = System.currentTimeMillis() + 60_000L
            while (System.currentTimeMillis() < deadline) {
                delay(1000)
                if (RESPONSE_FILE.exists() && RESPONSE_FILE.lastModified() > beforeMs) break
            }

            if (!RESPONSE_FILE.exists()) throw TermuxException("ask_claude.sh did not create a response file. Is Termux running?")
            if (RESPONSE_FILE.lastModified() <= beforeMs) throw TermuxException("Timed out waiting for Claude response from Termux.")

            val answer = RESPONSE_FILE.readText().trim()
            if (answer.startsWith("ERROR:")) throw TermuxException(answer)

            Turn(question = question, answer = answer, backend = Backend.Termux)
        }

    /**
     * Formats the conversation history into the prompt text so the single-turn ask_claude.sh
     * script receives full context, mirroring CTK's --system-prompt injection strategy.
     */
    private fun buildPrompt(history: List<Turn>, question: String): String {
        if (history.isEmpty()) return question
        return buildString {
            appendLine("The following is our conversation so far:")
            appendLine()
            history.forEach { t ->
                appendLine("[Human]: ${t.question}")
                appendLine("[Assistant]: ${t.answer}")
                appendLine()
            }
            appendLine("Continue the conversation. Answer only the new question below:")
            appendLine()
            append(question)
        }
    }
}
