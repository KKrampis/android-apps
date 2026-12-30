# android-apps

A collection of Android apps I've built, each from a one-shot prompt in Claude Opus 5.5.
Each one covers an everyday activity with open data or without the official app:
biking around NYC and New Jersey with open city data, browsing YouTube privately without
the YouTube app or an account, keeping bookmarks in sync with Chrome, saving AI search
answers without signing in to Google, researching stocks and backtesting portfolios
without a brokerage or finance account, reading Gmail and Google Calendar in one app, and
recording internet radio to the Internet Archive.
AppShelf, an app store for GitHub releases, installs and updates all of them.

Every app lives in its own top-level folder, has its own README, and has its own GitHub
Actions workflow that builds the APK and publishes it to [Releases](../../releases).

## The apps

### AppShelf: an app store for GitHub releases · [`appshelf/`](appshelf/)

Install every app in this repository from one place, without downloading APKs by hand. AppShelf
reads this repository's Releases by default, shows each app with its latest version and release
notes, installs it with one tap, and checks in the background for new versions of the apps you
have, with a notification and **Update all**. Add any other GitHub repository by pasting or sharing
its link. It works with repositories that hold one app or many, picks the right APK for the phone's
processor, can install older versions, and takes an optional GitHub token for private repositories
and higher rate limits. Install AppShelf first and it keeps the rest, and itself, up to date.

### ClipHarbor: private YouTube browsing · [`clipharbor/`](clipharbor/)

Browse and search YouTube without the app, an account or an API key. Audio first: videos
play and download as sound by default, with one tap to watch the picture. Watch with
quality selection and full screen, download videos or audio into folders you choose,
save videos, build playlists, and sync them to GitHub or JSONBin.io. Get a transcript from
YouTube's captions or with offline speech recognition on the phone, then send it to the
Claude app or any local AI app to summarize or ask about. Sharing a YouTube link to
ClipHarbor opens it there.

### BookmarkVault: bookmarks synced with Chrome · [`bookmarkvault/`](bookmarkvault/)

The Android version of the BookmarkVault Chrome extension. It keeps a bookmark library
on the phone and syncs it with Chrome through JSONBin.io, using the same JSON format, so
a library pushed from Chrome pulls on the phone and the other way round. Exports JSON and
Netscape HTML, and you can share any page from a browser to bookmark it.

### SearchVault: private AI search with saved answers · [`searchvault/`](searchvault/)

Search with Google's AI Mode in a private browser view, with no Google account. Cookies
and history are wiped before every search and sign-in is blocked. Every answer is saved
with its source links, so you can search, star, share or continue it later, and the
archive syncs to JSONBin.io. An optional Gemini mode with your own API key gives answers
with numbered citations.

### StockVault: stocks, analysis and portfolio backtests · [`stockvault/`](stockvault/)

Quotes, charts and key stats from Yahoo Finance and the Google Finance quote page, with
analysis over time (returns, volatility, drawdowns, beta, moving averages, RSI). Save stocks
in folders inside folders, build portfolios and backtest them with a starting amount, monthly
additions and rebalancing against the S&P 500, and compare portfolios side by side. Find
similar stocks with Google AI Mode in a private view, or with Claude: through the Claude app
(share its answer back to save the stocks) or built in with your own API key. Syncs to JSONBin.io.

### MailHarbor: Gmail and Google Calendar · [`mailharbor/`](mailharbor/)

Gmail with the same tabs as Gmail's own app (Primary, Promotions, Social, Updates, Forums) and Google
Calendar beside it, straight from the phone to Google. One-tap filters, full Gmail search, undo send,
swipe actions, Gmail filters as editable rules, a clean-up screen that unsubscribes and clears out busy
senders, and invitations you answer inside the email. Remote images and trackers are blocked until you
allow them. Works with your own free Google Cloud project, and has a sample mailbox to try first.

### MailVault: read your Gmail Takeout export · [`mailvault/`](mailvault/)

Open the Gmail part of a Google Takeout export (the `.mbox` file, or the whole `.zip` or `.tgz`) and read
it on the phone, offline. Browse All mail and every Gmail label, search the text of every email, read
formatted emails with their attachments, and follow whole conversations. It has no internet permission,
so nothing leaves the phone.

### BibleTrack: Bible reading tracker · [`bibletrack/`](bibletrack/)

Track your Bible reading by book, chapter and verse, through all 66 books of the Old and New
Testaments and the Apocrypha, including 3 and 4 Maccabees, 1 and 2 Esdras and Psalm 151. Mark single
verses, whole chapters or whole books, log a passage read on any day, and see your progress, streak
and a day-by-day reading log. Back up and restore progress as a file. No internet permission.

### SpokeMap: NYC and NJ biking with open data · [`spokemap/`](spokemap/)

A bike map for New York City and northern New Jersey built entirely on open data, with
no keys or accounts. Its layers are OpenStreetMap bike lanes and paths, live Citi Bike
stations with dock and bike availability (including Jersey City and Hoboken), the NYC DOT
bike network, and NJTPA bike level of traffic stress for northern New Jersey roads.

### Radio Recorder: record internet radio and archive it · [`radiorecorder/`](radiorecorder/)

Record internet radio stations in the background, around the clock or on a schedule, with
weekly program slots, one-off recordings and a time zone per station. Recordings are split into
one file per program when the stream's title changes, or every hour. Keep the original stream or
re-encode it to AAC, then upload each recording to the Internet Archive, with a separate
collection per station and tags for the date, time and program. A daily cleanup uploads anything
pending before it deletes local copies, so storage never fills up. The Android version of the
[Radio Recorder desktop app](https://github.com/KKrampis/radio-recorder-archive).

## Signing

All apps read the same four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Your keystore file, base64 encoded |
| `ANDROID_KEYSTORE_PASSWORD` | The keystore password |
| `ANDROID_KEY_ALIAS` | The key alias inside the keystore |
| `ANDROID_KEY_PASSWORD` | The key password |

If they are missing, the workflow still builds and signs the APK with a debug key and
shows a warning on the run. See [`clipharbor/README.md`](clipharbor/README.md#signing) for how to make the keystore.

## License

This repository and every app in it are free software, licensed under the
[GNU General Public License v3.0](LICENSE). You can redistribute and modify them under the
terms of that license. Each app folder carries its own copy of the license as well.

## Disclaimer

These apps are made for educational and hobbyist purposes only. They are provided "as is",
without warranty of any kind, express or implied, including but not limited to the warranties
of merchantability, fitness for a particular purpose and non-infringement. In no event shall the
authors be liable for any claim, damages or other liability arising from the use of this
software. They are not affiliated with or endorsed by any of the services they connect to, and
you are responsible for using them in line with those services' terms and the law where you live.
Nothing in StockVault is financial advice.
