package io.github.kkrampis.mailharbor.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.kkrampis.mailharbor.auth.NeedsSignIn
import io.github.kkrampis.mailharbor.data.Graph
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.Mailbox
import io.github.kkrampis.mailharbor.net.ApiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.TimeUnit

private val ONLINE = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

/** Looks for new unread mail in the chosen tabs every 15 minutes, the shortest Android allows. */
class MailWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = Graph.get(applicationContext)
        val settings = graph.settings
        if (!settings.signedIn || settings.demo) return Result.success()
        return try {
            val found = Mailbox.TABS.filter { it.category in settings.notifyCategories }
                .flatMap { graph.mail.list(it, "is:unread newer_than:2d", max = 15).rows }
                .distinctBy { it.id }
            // A conversation counts as new again when another message arrives in it.
            val keys = found.associateBy { "${it.id}@${it.date}" }
            val fresh = keys.filterKeys { it !in settings.notified }.values.toList()
            settings.notified = keys.keys
            // The first look after signing in only learns what is already there.
            if (settings.primed) Notifications.newMail(applicationContext, fresh.take(8)) else settings.primed = true
            Result.success()
        } catch (e: NeedsSignIn) {
            if (settings.primed) {
                settings.primed = false
                Notifications.problem(applicationContext, "Sign in again", "Google ended the sign-in, so new mail is not arriving. Open MailHarbor to continue.")
            }
            Result.success()
        } catch (e: IOException) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK = "mail-check"

        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) { wm.cancelUniqueWork(WORK); return }
            wm.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MailWorker>(15, TimeUnit.MINUTES).setConstraints(ONLINE).build(),
            )
        }
    }
}

/**
 * Sends a saved draft after the undo time. The email is in Gmail's Drafts from the start, so nothing is
 * lost if the phone turns off, and a repeated attempt cannot send twice: a sent draft no longer exists.
 */
class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("draft") ?: return Result.failure()
        val problem = try {
            Graph.get(applicationContext).gmail.sendDraft(id)
            return Result.success()
        } catch (e: NeedsSignIn) {
            "Sign in again, then send it from Drafts."
        } catch (e: ApiException) {
            if (e.code == 404) return Result.success()
            if ((e.code >= 500 || e.code == 429) && runAttemptCount < 5) return Result.retry()
            e.message.orEmpty() + " It is saved in Drafts."
        } catch (e: IOException) {
            if (runAttemptCount < 8) return Result.retry()
            "There was no connection. It is saved in Drafts."
        }
        Notifications.problem(applicationContext, "Email not sent", problem)
        return Result.failure()
    }

    companion object {
        private fun name(draftId: String) = "send-$draftId"

        fun enqueue(context: Context, draftId: String, delaySeconds: Int) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                name(draftId), ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SendWorker>().setInputData(workDataOf("draft" to draftId))
                    .setInitialDelay(delaySeconds.toLong(), TimeUnit.SECONDS).setConstraints(ONLINE).build(),
            )
        }

        /** Stops an email that is still waiting. False when it already went out. Not for the main thread. */
        fun cancel(context: Context, draftId: String): Boolean {
            val wm = WorkManager.getInstance(context)
            val waiting = wm.getWorkInfosForUniqueWork(name(draftId)).get().any { it.state == WorkInfo.State.ENQUEUED }
            if (waiting) wm.cancelUniqueWork(name(draftId)).result.get()
            return waiting
        }
    }
}

/** The Archive and Mark read buttons on a notification. */
class MailActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val thread = intent.getStringExtra(Notifications.EXTRA_THREAD) ?: return
        val remove = if (intent.getStringExtra("what") == ARCHIVE) listOf(Labels.INBOX, Labels.UNREAD) else listOf(Labels.UNREAD)
        Notifications.cancel(context, thread)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Graph.get(context).gmail.modify(thread, emptyList(), remove)
            } catch (e: IOException) {
                Notifications.problem(context, "Could not update the email", e.message ?: "Try again in the app.")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ARCHIVE = "archive"
        const val READ = "read"
    }
}
