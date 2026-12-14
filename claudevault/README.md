# ClaudeVault

A Claude AI chat app for Android. Chat interface modeled on [SearchVault](../searchvault), with two
backend modes that mirror the [CTK](https://github.com/KKrampis/ctk) `claude_code` provider strategy.

## Backends

### API mode (default)
Calls the Anthropic REST API directly with your key. Full conversation history is sent each turn
so Claude has multi-turn context, exactly as `ClaudeApi.kt` does in [StockVault](../stockvault).

Add your key: **Settings → API key** (`sk-ant-api03-…` from console.anthropic.com).

Models: `claude-haiku-5-5` (fast/cheap), `claude-sonnet-5-5`, `claude-opus-5-5`.

### Termux mode
Runs `~/.termux/tasker/ask_claude.sh` inside Termux via `RunCommandService` — no API key needed
in this app when the script uses a key already on the phone. This replicates the CTK
`claude -p <prompt>` subprocess strategy: conversation history is injected as a text prefix, the
script calls the Anthropic API via `curl`, and the reply is written to `/sdcard/claude_response.txt`
which the app reads back.

**Phone requirements:**
1. Termux installed (F-Droid / GitHub debug build)
2. `~/.termux/termux.properties` contains `allow-external-apps=true`
3. `~/.termux/tasker/ask_claude.sh` present (from the ADB setup session)
4. `~/.config/anthropic.key` set on the phone
5. Grant "All files access" permission to ClaudeVault in Android Settings → Apps

## Features
- Multi-turn conversations with full history
- Markdown rendering (headings, lists, code blocks, bold, italic, links)
- Conversations saved to the phone's private storage
- Share text from any app → "Ask Claude" to open a new chat with that text
- "Ask Claude" in the text-selection menu
- Starred chats in History

## Install

Build with Gradle or download the APK from [Releases](../../releases).

```bash
cd claudevault
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
