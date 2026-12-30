package io.github.kkrampis.mailharbor.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.kkrampis.mailharbor.MainActivity
import io.github.kkrampis.mailharbor.R
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.ThreadSummary

object Notifications {
    private const val MAIL = "mail"
    private const val PROBLEMS = "problems"
    private const val GROUP = "new-mail"
    const val EXTRA_THREAD = "thread"
    private const val SUMMARY_ID = 1
    private const val PROBLEM_ID = 2

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(MAIL, "New mail", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(
            NotificationChannel(PROBLEMS, "Sign-in and sending problems", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun newMail(context: Context, threads: List<ThreadSummary>) {
        for (t in threads) {
            val category = t.labels.firstOrNull { it in Labels.CATEGORIES && it != Labels.PERSONAL }
            val n = NotificationCompat.Builder(context, MAIL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(t.from.display)
                .setContentText(t.subject)
                .setSubText(category?.let { Labels.title(it) })
                .setStyle(NotificationCompat.BigTextStyle().bigText(t.subject + "\n" + t.snippet))
                .setWhen(t.date).setShowWhen(true)
                .setCategory(Notification.CATEGORY_EMAIL)
                .setContentIntent(open(context, t.id))
                .addAction(0, "Archive", action(context, MailActionReceiver.ARCHIVE, t.id))
                .addAction(0, "Mark read", action(context, MailActionReceiver.READ, t.id))
                .setGroup(GROUP).setAutoCancel(true).build()
            post(context, idOf(t.id), n)
        }
        if (threads.size > 1) {
            post(
                context, SUMMARY_ID,
                NotificationCompat.Builder(context, MAIL).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("${threads.size} new emails").setGroup(GROUP).setGroupSummary(true)
                    .setContentIntent(open(context, null)).setAutoCancel(true).build(),
            )
        }
    }

    fun problem(context: Context, title: String, text: String) = post(
        context, PROBLEM_ID,
        NotificationCompat.Builder(context, PROBLEMS).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open(context, null)).setAutoCancel(true).build(),
    )

    fun cancel(context: Context, threadId: String) = NotificationManagerCompat.from(context).cancel(idOf(threadId))
    fun cancelAll(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    private fun idOf(threadId: String) = threadId.hashCode() or 0x10000

    private fun open(context: Context, threadId: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setAction("open:" + threadId.orEmpty())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (threadId != null) intent.putExtra(EXTRA_THREAD, threadId)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun action(context: Context, what: String, threadId: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, MailActionReceiver::class.java).setAction("$what:$threadId").putExtra("what", what).putExtra(EXTRA_THREAD, threadId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun post(context: Context, id: Int, n: Notification) {
        if (!allowed(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (e: SecurityException) {
            // Notifications were turned off in the meantime.
        }
    }
}
