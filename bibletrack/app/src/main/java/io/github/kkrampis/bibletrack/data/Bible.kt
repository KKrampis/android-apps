package io.github.kkrampis.bibletrack.data

/** The three parts of the canon this app tracks. */
enum class Section(val title: String) {
    OLD("Old Testament"),
    APOCRYPHA("Apocrypha"),
    NEW("New Testament"),
}

/**
 * One book, with the number of verses in each of its chapters.
 * [id] is the stable OSIS-style key that saved progress is stored under.
 */
class Book(val id: String, val name: String, val section: Section, verseCounts: String) {
    /** verses[i] is the number of verses in chapter i + 1. */
    val verses: IntArray = verseCounts.split(',').map { it.trim().toInt() }.toIntArray()
    val chapters: Int get() = verses.size

    /** offsets[i] is the index of chapter i + 1, verse 1 among all verses of the book. */
    val offsets: IntArray = IntArray(verses.size).also {
        var sum = 0
        for (i in verses.indices) { it[i] = sum; sum += verses[i] }
    }
    val totalVerses: Int = verses.sum()

    fun versesIn(chapter: Int): Int = verses[chapter - 1]

    /** Index of (chapter, verse) among all verses of the book, both counted from 1. */
    fun index(chapter: Int, verse: Int): Int = offsets[chapter - 1] + verse - 1

    override fun toString() = name
}

/**
 * Every book of the Old Testament, the Apocrypha and the New Testament.
 *
 * Verse counts follow the versification of the SWORD Project: KJV for the 66 books of the Protestant
 * canon, and NRSV with Apocrypha for the deuterocanonical books, which takes in all books of the KJV 1611
 * Apocrypha plus 3 and 4 Maccabees and Psalm 151. Greek Esther is the whole Greek text of Esther, with its
 * additions; the Letter of Jeremiah is chapter 6 of Baruch, as in the KJV and NRSV.
 */
object Bible {
    val books: List<Book> = listOf(
        Book("Gen", "Genesis", Section.OLD, "31,25,24,26,32,22,24,22,29,32,32,20,18,24,21,16,27,33,38,18,34,24,20,67,34,35,46,22,35,43,55,32,20,31,29,43,36,30,23,23,57,38,34,34,28,34,31,22,33,26"),
        Book("Exod", "Exodus", Section.OLD, "22,25,22,31,23,30,25,32,35,29,10,51,22,31,27,36,16,27,25,26,36,31,33,18,40,37,21,43,46,38,18,35,23,35,35,38,29,31,43,38"),
        Book("Lev", "Leviticus", Section.OLD, "17,16,17,35,19,30,38,36,24,20,47,8,59,57,33,34,16,30,37,27,24,33,44,23,55,46,34"),
        Book("Num", "Numbers", Section.OLD, "54,34,51,49,31,27,89,26,23,36,35,16,33,45,41,50,13,32,22,29,35,41,30,25,18,65,23,31,40,16,54,42,56,29,34,13"),
        Book("Deut", "Deuteronomy", Section.OLD, "46,37,29,49,33,25,26,20,29,22,32,32,18,29,23,22,20,22,21,20,23,30,25,22,19,19,26,68,29,20,30,52,29,12"),
        Book("Josh", "Joshua", Section.OLD, "18,24,17,24,15,27,26,35,27,43,23,24,33,15,63,10,18,28,51,9,45,34,16,33"),
        Book("Judg", "Judges", Section.OLD, "36,23,31,24,31,40,25,35,57,18,40,15,25,20,20,31,13,31,30,48,25"),
        Book("Ruth", "Ruth", Section.OLD, "22,23,18,22"),
        Book("1Sam", "1 Samuel", Section.OLD, "28,36,21,22,12,21,17,22,27,27,15,25,23,52,35,23,58,30,24,42,15,23,29,22,44,25,12,25,11,31,13"),
        Book("2Sam", "2 Samuel", Section.OLD, "27,32,39,12,25,23,29,18,13,19,27,31,39,33,37,23,29,33,43,26,22,51,39,25"),
        Book("1Kgs", "1 Kings", Section.OLD, "53,46,28,34,18,38,51,66,28,29,43,33,34,31,34,34,24,46,21,43,29,53"),
        Book("2Kgs", "2 Kings", Section.OLD, "18,25,27,44,27,33,20,29,37,36,21,21,25,29,38,20,41,37,37,21,26,20,37,20,30"),
        Book("1Chr", "1 Chronicles", Section.OLD, "54,55,24,43,26,81,40,40,44,14,47,40,14,17,29,43,27,17,19,8,30,19,32,31,31,32,34,21,30"),
        Book("2Chr", "2 Chronicles", Section.OLD, "17,18,17,22,14,42,22,18,31,19,23,16,22,15,19,14,19,34,11,37,20,12,21,27,28,23,9,27,36,27,21,33,25,33,27,23"),
        Book("Ezra", "Ezra", Section.OLD, "11,70,13,24,17,22,28,36,15,44"),
        Book("Neh", "Nehemiah", Section.OLD, "11,20,32,23,19,19,73,18,38,39,36,47,31"),
        Book("Esth", "Esther", Section.OLD, "22,23,15,17,14,14,10,17,32,3"),
        Book("Job", "Job", Section.OLD, "22,13,26,21,27,30,21,22,35,22,20,25,28,22,35,22,16,21,29,29,34,30,17,25,6,14,23,28,25,31,40,22,33,37,16,33,24,41,30,24,34,17"),
        Book("Ps", "Psalms", Section.OLD, "6,12,8,8,12,10,17,9,20,18,7,8,6,7,5,11,15,50,14,9,13,31,6,10,22,12,14,9,11,12,24,11,22,22,28,12,40,22,13,17,13,11,5,26,17,11,9,14,20,23,19,9,6,7,23,13,11,11,17,12,8,12,11,10,13,20,7,35,36,5,24,20,28,23,10,12,20,72,13,19,16,8,18,12,13,17,7,18,52,17,16,15,5,23,11,13,12,9,9,5,8,28,22,35,45,48,43,13,31,7,10,10,9,8,18,19,2,29,176,7,8,9,4,8,5,6,5,6,8,8,3,18,3,3,21,26,9,8,24,13,10,7,12,15,21,10,20,14,9,6"),
        Book("Prov", "Proverbs", Section.OLD, "33,22,35,27,23,35,27,36,18,32,31,28,25,35,33,33,28,24,29,30,31,29,35,34,28,28,27,28,27,33,31"),
        Book("Eccl", "Ecclesiastes", Section.OLD, "18,26,22,16,20,12,29,17,18,20,10,14"),
        Book("Song", "Song of Solomon", Section.OLD, "17,17,11,16,16,13,13,14"),
        Book("Isa", "Isaiah", Section.OLD, "31,22,26,6,30,13,25,22,21,34,16,6,22,32,9,14,14,7,25,6,17,25,18,23,12,21,13,29,24,33,9,20,24,17,10,22,38,22,8,31,29,25,28,28,25,13,15,22,26,11,23,15,12,17,13,12,21,14,21,22,11,12,19,12,25,24"),
        Book("Jer", "Jeremiah", Section.OLD, "19,37,25,31,31,30,34,22,26,25,23,17,27,22,21,21,27,23,15,18,14,30,40,10,38,24,22,17,32,24,40,44,26,22,19,32,21,28,18,16,18,22,13,30,5,28,7,47,39,46,64,34"),
        Book("Lam", "Lamentations", Section.OLD, "22,22,66,22,22"),
        Book("Ezek", "Ezekiel", Section.OLD, "28,10,27,17,17,14,27,18,11,22,25,28,23,23,8,63,24,32,14,49,32,31,49,27,17,21,36,26,21,26,18,32,33,31,15,38,28,23,29,49,26,20,27,31,25,24,23,35"),
        Book("Dan", "Daniel", Section.OLD, "21,49,30,37,31,28,28,27,27,21,45,13"),
        Book("Hos", "Hosea", Section.OLD, "11,23,5,19,15,11,16,14,17,15,12,14,16,9"),
        Book("Joel", "Joel", Section.OLD, "20,32,21"),
        Book("Amos", "Amos", Section.OLD, "15,16,15,13,27,14,17,14,15"),
        Book("Obad", "Obadiah", Section.OLD, "21"),
        Book("Jonah", "Jonah", Section.OLD, "17,10,10,11"),
        Book("Mic", "Micah", Section.OLD, "16,13,12,13,15,16,20"),
        Book("Nah", "Nahum", Section.OLD, "15,13,19"),
        Book("Hab", "Habakkuk", Section.OLD, "17,20,19"),
        Book("Zeph", "Zephaniah", Section.OLD, "18,15,20"),
        Book("Hag", "Haggai", Section.OLD, "15,23"),
        Book("Zech", "Zechariah", Section.OLD, "21,13,10,14,11,15,14,23,17,12,17,14,9,21"),
        Book("Mal", "Malachi", Section.OLD, "14,17,18,6"),
        Book("Tob", "Tobit", Section.APOCRYPHA, "22,14,17,21,22,18,16,21,6,13,18,22,17,15"),
        Book("Jdt", "Judith", Section.APOCRYPHA, "16,28,10,15,24,21,32,36,14,23,23,20,20,19,14,25"),
        Book("EsthGr", "Greek Esther", Section.APOCRYPHA, "22,23,15,17,14,14,10,17,32,13,12,6,18,19,16,24"),
        Book("Wis", "Wisdom of Solomon", Section.APOCRYPHA, "16,24,19,20,23,25,30,21,18,21,26,27,19,31,19,29,21,25,22"),
        Book("Sir", "Sirach", Section.APOCRYPHA, "30,18,31,31,15,37,36,19,18,31,34,18,26,27,20,30,32,33,30,31,28,27,27,34,26,29,30,26,28,25,31,24,33,31,26,31,31,34,35,30,22,25,33,23,26,20,25,25,16,29,30"),
        Book("Bar", "Baruch", Section.APOCRYPHA, "22,35,37,37,9,73"),
        Book("PrAzar", "Prayer of Azariah", Section.APOCRYPHA, "68"),
        Book("Sus", "Susanna", Section.APOCRYPHA, "64"),
        Book("Bel", "Bel and the Dragon", Section.APOCRYPHA, "42"),
        Book("1Macc", "1 Maccabees", Section.APOCRYPHA, "64,70,60,61,68,63,50,32,73,89,74,53,53,49,41,24"),
        Book("2Macc", "2 Maccabees", Section.APOCRYPHA, "36,32,40,50,27,31,42,36,29,38,38,45,26,46,39"),
        Book("1Esd", "1 Esdras", Section.APOCRYPHA, "58,30,24,63,73,34,15,96,55"),
        Book("PrMan", "Prayer of Manasseh", Section.APOCRYPHA, "15"),
        Book("AddPs", "Psalm 151", Section.APOCRYPHA, "7"),
        Book("3Macc", "3 Maccabees", Section.APOCRYPHA, "29,33,30,21,51,41,23"),
        Book("2Esd", "2 Esdras", Section.APOCRYPHA, "40,48,36,52,56,59,140,63,47,59,46,51,58,48,63,78"),
        Book("4Macc", "4 Maccabees", Section.APOCRYPHA, "35,24,21,26,38,35,23,29,32,21,27,19,27,20,32,25,24,24"),
        Book("Matt", "Matthew", Section.NEW, "25,23,17,25,48,34,29,34,38,42,30,50,58,36,39,28,27,35,30,34,46,46,39,51,46,75,66,20"),
        Book("Mark", "Mark", Section.NEW, "45,28,35,41,43,56,37,38,50,52,33,44,37,72,47,20"),
        Book("Luke", "Luke", Section.NEW, "80,52,38,44,39,49,50,56,62,42,54,59,35,35,32,31,37,43,48,47,38,71,56,53"),
        Book("John", "John", Section.NEW, "51,25,36,54,47,71,53,59,41,42,57,50,38,31,27,33,26,40,42,31,25"),
        Book("Acts", "Acts", Section.NEW, "26,47,26,37,42,15,60,40,43,48,30,25,52,28,41,40,34,28,41,38,40,30,35,27,27,32,44,31"),
        Book("Rom", "Romans", Section.NEW, "32,29,31,25,21,23,25,39,33,21,36,21,14,23,33,27"),
        Book("1Cor", "1 Corinthians", Section.NEW, "31,16,23,21,13,20,40,13,27,33,34,31,13,40,58,24"),
        Book("2Cor", "2 Corinthians", Section.NEW, "24,17,18,18,21,18,16,24,15,18,33,21,14"),
        Book("Gal", "Galatians", Section.NEW, "24,21,29,31,26,18"),
        Book("Eph", "Ephesians", Section.NEW, "23,22,21,32,33,24"),
        Book("Phil", "Philippians", Section.NEW, "30,30,21,23"),
        Book("Col", "Colossians", Section.NEW, "29,23,25,18"),
        Book("1Thess", "1 Thessalonians", Section.NEW, "10,20,13,18,28"),
        Book("2Thess", "2 Thessalonians", Section.NEW, "12,17,18"),
        Book("1Tim", "1 Timothy", Section.NEW, "20,15,16,16,25,21"),
        Book("2Tim", "2 Timothy", Section.NEW, "18,26,17,22"),
        Book("Titus", "Titus", Section.NEW, "16,15,15"),
        Book("Phlm", "Philemon", Section.NEW, "25"),
        Book("Heb", "Hebrews", Section.NEW, "14,18,19,16,14,20,28,13,28,39,40,29,25"),
        Book("Jas", "James", Section.NEW, "27,26,18,17,20"),
        Book("1Pet", "1 Peter", Section.NEW, "25,25,22,19,14"),
        Book("2Pet", "2 Peter", Section.NEW, "21,22,18"),
        Book("1John", "1 John", Section.NEW, "10,29,24,21,21"),
        Book("2John", "2 John", Section.NEW, "13"),
        Book("3John", "3 John", Section.NEW, "14"),
        Book("Jude", "Jude", Section.NEW, "25"),
        Book("Rev", "Revelation", Section.NEW, "20,29,22,11,14,17,17,13,21,11,19,17,18,20,8,21,18,24,21,15,27,21"),
    )

    private val byId = books.associateBy { it.id }

    fun book(id: String): Book? = byId[id]

    fun books(section: Section): List<Book> = books.filter { it.section == section }

    /** The book after [book] in reading order, among [included] books. */
    fun next(book: Book, included: List<Book> = books): Book? =
        included.getOrNull(included.indexOf(book) + 1)

    fun previous(book: Book, included: List<Book> = books): Book? =
        included.getOrNull(included.indexOf(book) - 1)
}
