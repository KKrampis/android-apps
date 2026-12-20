# BibleTrack for Android

Track your Bible reading by book, chapter and verse, across the Old Testament, the Apocrypha and
the New Testament. Everything stays on the phone.

## What it covers

- **Old Testament**: all 39 books.
- **Apocrypha**: Tobit, Judith, Greek Esther (Esther with its additions), Wisdom of Solomon, Sirach,
  Baruch (with the Letter of Jeremiah as chapter 6), the Prayer of Azariah, Susanna, Bel and the
  Dragon, 1 and 2 Maccabees, 1 Esdras, the Prayer of Manasseh, Psalm 151, 3 Maccabees, 2 Esdras and
  4 Maccabees. That is every book of the KJV 1611 Apocrypha plus the extra books of the Orthodox
  canon. You can hide the Apocrypha from the menu.
- **New Testament**: all 27 books.

Chapter and verse counts follow the KJV versification for the 66 books (1,189 chapters, 31,102 verses)
and the NRSV with Apocrypha for the deuterocanonical books, as published by the SWORD Project.

## Using it

- **Home** shows how much of the Bible you have read, by verses, chapters and books, your daily
  streak, and a **Continue** button that opens the chapter you are on. Each book shows its progress;
  sections fold away.
- **A book** shows every chapter as a square that fills as you read it. Tap a chapter to mark its
  verses, or long-press it to mark the whole chapter read (or clear it). The menu marks or clears the
  whole book.
- **A chapter** shows every verse. Tap a verse to mark it read or unread, long-press a verse to mark
  everything up to it, or tap **Chapter read** to finish the chapter and move on to the next one.
  Previous and next go across books.
- **Log reading** enters a passage such as Genesis 1:1 to 3:24 on any day, for reading done away
  from the phone.
- **Reading log** lists what you read each day, with your streak and how many days you read in the
  last 30. Readings that carry on from each other on the same day are merged into one entry.
- **Back up** and **restore** your progress as a JSON file from the menu, to move it to another phone.

## Privacy

BibleTrack has no internet permission. Progress is saved in the app's own storage and included in
Android's own device backup.

## Building

```sh
cd bibletrack
./gradlew testReleaseUnitTest assembleRelease
```

The GitHub workflow `.github/workflows/bibletrack.yml` builds and signs the APK on every push and
publishes a release from `main`. See the top-level README for signing secrets.

## License

Free software under the [GNU General Public License v3.0](LICENSE). Provided "as is", without
warranty of any kind, for educational and hobbyist purposes.
