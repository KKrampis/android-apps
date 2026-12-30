package io.github.kkrampis.mailharbor

import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Walks through the app on a device with the sample mailbox, saving a picture of each screen. */
@RunWith(AndroidJUnit4::class)
class SampleMailTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    // The test library matches nodes on the test's own thread, which Compose refuses while the app is
    // drawing on the main thread. Matching on the main thread keeps the two from colliding.
    private fun onMain(m: SemanticsMatcher) = SemanticsMatcher(m.description) { node -> rule.runOnUiThread { m.matches(node) } }
    private fun onNode(m: SemanticsMatcher) = rule.onNode(onMain(m))
    private fun onAllNodes(m: SemanticsMatcher) = rule.onAllNodes(onMain(m))

    private fun waitFor(m: SemanticsMatcher, millis: Long = 15_000) =
        rule.waitUntil(millis) { onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
    private fun text(s: String) = hasText(s, substring = true)
    private fun tap(m: SemanticsMatcher) { waitFor(m); onAllNodes(m).onFirst().performClick(); rule.waitForIdle() }
    private fun tap(s: String) = tap(text(s))
    private fun icon(s: String) = tap(hasContentDescription(s))
    private fun type(field: String, value: String) {
        val m = hasSetTextAction().and(text(field))
        waitFor(m)
        onAllNodes(m).onFirst().performTextInput(value)
    }
    private fun folder(name: String) {
        icon("Folders and labels")
        val m = hasText(name).and(hasClickAction()).and(hasAnyAncestor(hasTestTag("drawer")))
        onNode(hasTestTag("drawer")).performScrollToNode(hasText(name))
        onNode(m).performClick()
        rule.waitForIdle()
    }
    private fun gone(m: SemanticsMatcher) = rule.waitUntil(15_000) { onAllNodes(m).fetchSemanticsNodes().isEmpty() }

    private fun picture(name: String) {
        rule.waitForIdle()
        Thread.sleep(700)
        val i = InstrumentationRegistry.getInstrumentation()
        val dir = File(i.targetContext.getExternalFilesDir(null), "pictures").apply { mkdirs() }
        i.uiAutomation.takeScreenshot()?.let { b -> File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun walkThrough() {
        tap("First time?")
        waitFor(text("SHA-1"))
        picture("01-setup")
        onNode(text("Try it with sample mail")).performScrollTo()
        tap("Try it with sample mail")
        waitFor(text("Cabin weekend plans"))
        waitFor(text("Next:").or(text("Team check-in")).or(text("Your hold is ready")))
        picture("02-primary")

        // Tabs and filters
        tap("Promotions")
        waitFor(text("Winter sale"))
        gone(text("Cabin weekend plans"))
        picture("03-promotions")
        tap("Winter sale")
        waitFor(text("Show images"))
        waitFor(text("Unsubscribe"))
        picture("04-formatted")
        icon("Back")

        // Swiping archives, and undo brings it back
        waitFor(text("A new roast has landed"))
        onNode(text("A new roast has landed").and(hasClickAction())).performTouchInput { swipeRight() }
        gone(text("A new roast has landed"))
        waitFor(text("Archived"))
        tap("Undo")
        waitFor(text("A new roast has landed"))

        // Answering an invitation
        tap("Primary")
        tap("Invitation: Sunset ride")
        waitFor(text("Pier 84"))
        tap(hasText("Yes"))
        waitFor(text("Answer sent"))
        picture("05-invitation")
        icon("Back")

        // A conversation, a reply and undo-send time
        tap("Cabin weekend plans")
        waitFor(text("cabin-confirmation.txt"))
        picture("06-conversation")
        tap(hasText("Reply", substring = true).and(hasClickAction()))
        type("Write your email", "See you there!")
        picture("07-reply")
        icon("Send")
        waitFor(text("Sending"))
        icon("Back")
        Thread.sleep(16_000)
        icon("Folders and labels")
        picture("08-folders")
        InstrumentationRegistry.getInstrumentation().runOnMainSync { rule.activity.onBackPressedDispatcher.onBackPressed() }
        folder("Sent")
        waitFor(text("See you there!"), 30_000)
        folder("Drafts")
        waitFor(text("No mail in Drafts"))

        // Calendar
        tap(hasText("Calendar").and(hasClickAction()))
        waitFor(text("Lunch with Priya"))
        picture("09-calendar")
        // Must work while the "Sending" message is still up
        icon("New event")
        type("Title", "Piano practice")
        picture("10-new-event")
        tap("Save")
        waitFor(text("Event created"))
        tap("Piano practice")
        waitFor(hasContentDescription("Edit"))
        icon("Back")

        // Search, rules, clean-up and settings
        tap(hasText("Mail").and(hasClickAction()))
        folder("Clean up senders")
        waitFor(text("Trailhead Outfitters"))
        picture("11-clean-up")
        icon("Back")
        folder("Rules")
        waitFor(text("No rules yet"))
        icon("New rule")
        type("From", "news@trailhead.example")
        onNode(hasText("Updates").and(hasClickAction())).performScrollTo().performClick()
        picture("12-rule")
        tap("Save")
        waitFor(text("Put it in Updates"))
        icon("Back")
        tap("Search mail")
        waitFor(text("has:attachment"))
        onNode(hasSetTextAction()).performTextInput("cabin")
        icon("Search")
        waitFor(text("Cabin weekend plans").and(hasClickAction()))
        picture("13-search")
    }
}
