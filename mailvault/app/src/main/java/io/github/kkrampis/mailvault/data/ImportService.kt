package io.github.kkrampis.mailvault.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import io.github.kkrampis.mailvault.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Runs an import in the foreground, so a multi-gigabyte mailbox keeps indexing when the screen is off
 * or the user switches apps. Progress shows in a notification and in [ImportProgress].
 */
class ImportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            ImportProgress.cancelled = true
            return START_NOT_STICKY
        }
        startInForeground(notification("Starting import…", null))
        if (job?.isActive == true) return START_NOT_STICKY

        val uri = intent?.getStringExtra(EXTRA_URI)
        val sourceId = intent?.getLongExtra(EXTRA_SOURCE, -1L) ?: -1L
        val importer = Importer(applicationContext)
        job = scope.launch {
            val watcher = launch {
                ImportProgress.state.collectLatest { s ->
                    if (s != null && s.running) {
                        val text = "${s.fileName}: ${s.messages} emails" + (s.fraction?.let { " · ${(it * 100).toInt()}%" } ?: "")
                        manager().notify(NOTIFICATION_ID, notification(text, s.fraction))
                    }
                }
            }
            try {
                when {
                    uri != null -> importer.import(Uri.parse(uri))
                    sourceId >= 0 -> MailDb.get(applicationContext).sources().firstOrNull { it.id == sourceId }?.let { importer.reindex(it) }
                }
            } finally {
                watcher.cancel()
                val s = ImportProgress.state.value
                showResult(s)
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun showResult(s: ImportState?) {
        val text = when {
            s == null -> "Import finished"
            s.error != null -> "Import failed: ${s.error}"
            s.step == "Stopped" -> "Stopped after ${s.messages} emails"
            else -> "${s.fileName}: ${s.messages} emails ready"
        }
        manager().notify(
            NOTIFICATION_ID,
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("MailVault")
                .setContentText(text)
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun notification(text: String, fraction: Float?): Notification {
        ensureChannel()
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, ImportService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Importing email")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .setProgress(1000, ((fraction ?: 0f) * 1000).toInt(), fraction == null)
            .addAction(Notification.Action.Builder(null, "Stop", cancel).build())
            .build()
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ensureChannel() {
        manager().createNotificationChannel(NotificationChannel(CHANNEL, "Imports", NotificationManager.IMPORTANCE_LOW))
    }

    private fun manager() = getSystemService(NotificationManager::class.java)

    companion object {
        private const val CHANNEL = "import"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_URI = "uri"
        private const val EXTRA_SOURCE = "source"
        private const val ACTION_CANCEL = "cancel"

        fun import(context: Context, uri: Uri) {
            context.startForegroundService(Intent(context, ImportService::class.java).putExtra(EXTRA_URI, uri.toString()))
        }

        fun reindex(context: Context, sourceId: Long) {
            context.startForegroundService(Intent(context, ImportService::class.java).putExtra(EXTRA_SOURCE, sourceId))
        }

        fun cancel(context: Context) {
            ImportProgress.cancelled = true
        }
    }
}
