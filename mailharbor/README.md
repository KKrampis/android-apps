# MailHarbor for Android

Gmail and Google Calendar in one app, with the same tabs as Gmail: **Primary, Promotions, Social,
Updates and Forums**. It talks straight to Google from the phone. There is no server in between, no
ads and no tracking.

Want to look first? Press **Try it with sample mail** on the first screen. No account is needed.

## Features

**Mail**
- Gmail's own category tabs with unread counts, plus Starred, Important, Sent, Drafts, All mail, Spam,
  Trash and your labels.
- One-tap filters on any view: Unread, Starred, Attachments, Last 7 days, Important, To me.
- Gmail search with all its operators (`from:`, `has:attachment`, `older_than:1y`…).
- Swipe to archive or trash (you choose the actions), select many at once, undo, move mail between tabs.
- Conversations with formatted mail, attachments and inline images.
- Write, reply, reply all and forward, with attachments, drafts, a signature, address suggestions and
  **undo send**.
- **Rules**: your Gmail filters. Send a sender to a tab, label it, skip the inbox, and apply the rule to
  the mail you already have.
- **Clean up senders**: who fills up Promotions, with Unsubscribe, Archive all and Trash all for each.
- Notifications for the tabs you choose (Primary by default), with Archive and Mark read buttons.
- Lists and opened mail are kept on the phone, so they can be read offline.

**Calendar**
- Month view with the day's events, for all your calendars.
- Create, edit and delete events, with guests, repeats and video call links. Quick add understands
  "Lunch with Maria Friday 1pm".
- Answer invitations with Yes, Maybe or No inside the email.
- Turn an email into an event, email an event's guests, and see your next event above the inbox.

## Setting up Google access (once)

Google lets an app read Gmail only through a Google Cloud project it knows. You make your own, for free.
Use Google's **Personal mode**: it works only for the account that created it, needs no review, and has no
weekly sign-in. The app shows these steps too, with buttons and the values to copy.

1. Open [Google Cloud's Personal mode page](https://console.cloud.google.com/auth/overview/personal),
   signed in with the Gmail account you want to use. Choose **Android** as the application type. Paste
   the package name `io.github.kkrampis.mailharbor` and the **SHA-1 fingerprint** that MailHarbor shows
   under "First time? Set up Google access".
2. In the same project, enable the
   [Gmail API](https://console.cloud.google.com/apis/library/gmail.googleapis.com) and the
   [Google Calendar API](https://console.cloud.google.com/apis/library/calendar-json.googleapis.com).
3. In MailHarbor press **Sign in with Google**, pick the same account and tick every box. A new project
   can take a few minutes to start working.

**No Google Play services on the phone?** Choose **Desktop app** instead of Android in step 1, then paste
the client ID and secret under "Sign in with a browser".

Google documents Personal mode in
[Get started with the Google Auth Platform](https://support.google.com/cloud/answer/15544987) and
[Manage app audience](https://support.google.com/cloud/answer/15549945).

### Keep the signing key the same

The SHA-1 belongs to the key that signs the APK. If the key changes, updates no longer install over the
old app, and Google sign-in stops until the new SHA-1 is added to the project. Without your own keystore,
the workflow signs with a debug key kept in GitHub's cache, and refreshes it twice a week so that it does
not expire. Your own keystore, added as the four `ANDROID_*` secrets in the top-level README, is the
lasting fix. Adding it changes the key once, for every app in this repository.

## Privacy

- Access: read, change and send mail, manage filters, read and change calendar events. The app never
  deletes mail for good; it only moves it to Trash.
- With Play services sign-in the app stores no password or long-lived token. With browser sign-in the
  token is encrypted with a key in the Android Keystore.
- JavaScript in emails is always off, and remote images stay blocked until you allow them, for one email
  or for a sender.
- Backup is off, and signing out removes everything kept on the phone.
- You can take the access back at any time at
  [myaccount.google.com/connections](https://myaccount.google.com/connections).

## Limits

- One account at a time.
- New mail is checked about every 15 minutes, the shortest that Android allows without a server.
- Snoozed mail and scheduled sending are not available to other apps through Google's Gmail API.
- Editing or deleting a repeating event changes that one day only.
- A draft written with formatting elsewhere opens as plain text.

## Building

```sh
cd mailharbor
./gradlew testReleaseUnitTest assembleRelease
```

The app's Gmail and Calendar code is tested against a small pretend Google (`DemoTransport`), the same
one behind the sample mail. The GitHub workflow `.github/workflows/mailharbor.yml` builds and signs the
APK on every push and publishes a release from `main`.
