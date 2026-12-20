# TermMail — Android UI for neomutt + notmuch on Termux

## What it is

A native Android app that wraps a local `mbsync + notmuch + neomutt` email stack running in Termux. It gives a Gmail-tabs-style home screen with real header-based filtering (List-Unsubscribe, List-Post, etc.) — something no other free Android email app supports — while delegating all actual email logic to the proven terminal tools.

## Architecture

```
TermMail (Android UI)
    │
    ├── reads unread counts  → notmuch search --format=json (via Termux RUN_COMMAND)
    ├── reads message list   → notmuch search --format=json tag:inbox
    ├── opens message        → fires Termux intent → neomutt -e "push <search>"
    ├── compose              → fires Termux intent → neomutt -e "m"
    └── sync trigger         → fires Termux intent → mbsync -a && notmuch new
```

Same Termux RUN_COMMAND intent pattern as ClaudeVault (`com.termux.RUN_COMMAND`).

## Screens

### 1. Home — Tag Folders
Displays Gmail-style folder cards, each showing unread count. Tapping opens the message list for that tag.

| Card | notmuch query |
|------|--------------|
| Inbox | `tag:inbox and not tag:promotions and not tag:social and not tag:forums` |
| Promotions | `tag:promotions` |
| Social | `tag:social` |
| Forums | `tag:forums` |
| Starred | `tag:flagged` |
| All Mail | `tag:inbox` |

Unread counts fetched via:
```bash
notmuch count tag:inbox and tag:unread
```

Sync button (top right): triggers `mbsync -a && notmuch new`, shows spinner, refreshes counts on completion.

### 2. Message List
RecyclerView of messages for the selected tag. Each row shows:
- Sender name / email
- Subject
- Date (relative: "2h ago", "Mon")
- Unread indicator (bold)
- Star toggle

Data from:
```bash
notmuch search --format=json --output=summary "tag:inbox and tag:unread" 
```

### 3. Message View
Renders the email body. For HTML emails: WebView render. For plain text: TextView with monospace font.

Fetched via:
```bash
notmuch show --format=json id:<message-id>
```

Action bar: Reply (opens neomutt compose), Archive (`notmuch tag -inbox`), Delete (`notmuch tag +deleted`), Star.

### 4. Compose
Simple compose form: To, Subject, Body. Fires Termux to send via msmtp:
```bash
echo -e "To: $TO\nSubject: $SUBJ\n\n$BODY" | msmtp $TO
```

## Filter rules (notmuch post-new hook)

Stored at `~/.mail/hooks/post-new` in Termux:
```bash
#!/data/data/com.termux/files/usr/bin/bash
notmuch tag +promotions -- tag:new and header:List-Unsubscribe
notmuch tag +forums     -- tag:new and header:List-Post
notmuch tag +social     -- tag:new and from:facebook.com
notmuch tag +social     -- tag:new and from:linkedin.com
notmuch tag +social     -- tag:new and from:twitter.com
notmuch tag +social     -- tag:new and from:instagram.com
notmuch tag -new        -- tag:new
```

## Terminal stack setup (pre-requisite — automated via ADB)

Packages: `neomutt notmuch isync msmtp` (all in Termux repos).

Config files pushed via ADB:
- `~/.mbsyncrc` — Gmail IMAP sync via OAuth2 (`AuthMechs XOAUTH2`)
- `~/.notmuch-config` — notmuch database config
- `~/.muttrc` — neomutt config pointing at Maildir + notmuch
- `~/.msmtprc` — SMTP send via OAuth2 (`auth oauthbearer`)
- `~/.mail/oauth2_token.py` — OAuth2 token helper (no app password needed)
- `~/.mail/hooks/post-new` — filter rules (executable)

### Gmail OAuth2 setup (one-time, interactive in Termux)

App passwords are no longer supported by Google. Authentication uses OAuth2 via `~/.mail/oauth2_token.py` — a self-contained Python script using Mutt's registered Google OAuth client credentials (public, for personal mail clients).

```bash
# 1. Install packages
pkg install -y neomutt notmuch isync msmtp

# 2. One-time OAuth2 authorization — prints a URL, open it in Fennec
python3 ~/.mail/oauth2_token.py --authorize
# Google login → Allow → callback to localhost:8080 → token saved

# 3. First sync and index
mkdir -p ~/Maildir
mbsync -a           # fetches all mail — takes a few minutes first time
notmuch new         # indexes + applies filter tags

# 4. Open
neomutt
```

After setup, `PassCmd` and `passwordeval` in mbsyncrc/msmtprc call `oauth2_token.py` automatically on every sync — it refreshes the token silently when needed. No user interaction after the initial authorize step.

## Implementation notes

- Reuse `RUN_COMMAND` intent from ClaudeVault for all Termux calls
- `notmuch search --format=json` returns structured data — no parsing needed
- WebView for HTML bodies: use same isolated WebView precaution as documented (clear cookies after, or use a separate WebView instance)
- Background sync: use `WorkManager` with 15-minute periodic sync, fires `mbsync -a && notmuch new` via Termux
- Notification on new mail: check `notmuch count tag:unread and tag:new` after sync, post notification if > 0
- Credentials: app password stored in Android Keystore (not plaintext)

## Privacy notes

- All email stored locally in Maildir at `~/storage/shared/Mail/` (accessible to Termux)
- notmuch database at `~/.mail/.notmuch/`
- No third-party services — only your Gmail IMAP server
- App password in Android Keystore, never in a file

## Similar apps in this repo

- ClaudeVault — same Termux RUN_COMMAND pattern, reference for intent wiring
- AppShelf — reference for RecyclerView + card layout patterns
