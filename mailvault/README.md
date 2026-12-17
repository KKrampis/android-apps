# MailVault for Android

Read your Gmail archive from a **Google Takeout** export on the phone, offline: browse by label,
search every email, read them with their formatting and attachments, and follow conversations.

## What Takeout gives you

Gmail in Takeout is not OPML (that format is for feed lists). It is **mbox**: one plain-text file that
holds every email one after another, each starting with a `From …` line. Takeout puts it at
`Takeout/Mail/All mail Including Spam and Trash.mbox` inside a `.zip` or `.tgz` download, and adds two
Gmail headers to every email:

- `X-Gmail-Labels`: the email's labels, such as `Inbox,Important,Category Promotions,Trips`
- `X-GM-THRID`: the conversation it belongs to

MailVault reads all of that.

## Using it

1. At [takeout.google.com](https://takeout.google.com), choose **Deselect all**, tick **Mail**, create the
   export as `.zip` or `.tgz`, and download it to the phone.
2. In MailVault, tap **Open a Takeout file** and pick either:
   - the Takeout **archive** (`.zip` or `.tgz`): every `.mbox` inside is copied into the app's storage
     while it is indexed, in one pass, so you can delete the download afterwards; or
   - an **`.mbox` file** you unzipped yourself: it is read where it is, with no extra space used.
     Keep it in place, because emails are read back from it when you open them.
3. Indexing runs in the background with a progress notification and can be stopped. A large mailbox
   (several GB) takes a while; you can browse what is already indexed while it runs.

## Features

- **All mail and labels**: a drawer with Gmail's system labels (Inbox, Starred, Sent, Drafts, Spam,
  Trash…), categories and your own labels, with counts.
- **Search** across subject, people and the text of every email, matching the start of words. Use
  `from:`, `to:` or `subject:` to search one field, and `"quotes"` for a phrase. Filter to emails with
  attachments, sort newest or oldest first.
- **Reading**: formatted HTML emails (JavaScript off, images sent inside the email shown) or plain text
  with tappable links, full headers, labels, and a link to the whole conversation.
- **Attachments**: open them in another app or save them anywhere; forwarded emails open as `.eml`.
- **Save an email as `.eml`** to open it in any mail program.
- Several mbox files can be imported side by side and removed again.

## Privacy

MailVault has **no internet permission**. Your email never leaves the phone, and remote images and
tracking pixels in emails can't load. Links you tap open in your browser. App backup is off.

## How it works

The mbox file is scanned once. For each email MailVault stores where it starts in the file, its
headers, labels, a short preview and a full-text index (SQLite FTS4) of its text. Opening an email reads
just those bytes back from the file and parses the MIME structure (multipart, base64,
quoted-printable, RFC 2047 encoded headers, RFC 2231 file names, character sets). The parser is plain
Kotlin with unit tests in `app/src/test`.

## Building

```sh
cd mailvault
./gradlew testReleaseUnitTest assembleRelease
```

The GitHub workflow `.github/workflows/mailvault.yml` builds and signs the APK on every push and
publishes a release from `main`. See the top-level README for signing secrets.
