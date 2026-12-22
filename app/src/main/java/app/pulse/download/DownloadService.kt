package app.pulse.download

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

private const val CHANNEL = "downloads"
private const val NOTIFICATION_ID = 2001   // Media3's playback notification is 1001
private const val WAKE_TIMEOUT_MS = 10 * 60_000L

/**
 * Keeps the process foreground (and the CPU on) while [DownloadManager] has downloads queued or running; it does
 * no downloading itself. Stops as soon as nothing is left, including after Failed items.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null
    private var lastStartId = 0
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "emma:download")
            .apply { setReferenceCounted(false) }
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW).setName("Downloads").build(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        // Must happen for every startForegroundService(), even if everything has finished meanwhile.
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(DownloadManager.items.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        watcher?.cancel()
        watcher = scope.launch {
            combine(DownloadManager.items, DownloadManager.onWifi) { items, _ -> items }.conflate().collect { items ->
                if (items.none { it.pending }) {
                    stopSelf(lastStartId)   // ignored if a newer start is on its way
                } else {
                    if (items.any { it.status == DlStatus.Downloading }) wakeLock.acquire(WAKE_TIMEOUT_MS) else releaseWakeLock()
                    runCatching { NotificationManagerCompat.from(this@DownloadService).notify(NOTIFICATION_ID, notification(items)) }
                    delay(1000)   // progress ticks far faster than a notification may be updated
                }
            }
        }
        return START_NOT_STICKY
    }

    private val DownloadItem.pending get() = status == DlStatus.Queued || status == DlStatus.Downloading

    private fun notification(items: List<DownloadItem>): Notification {
        val pending = items.filter { it.pending }
        val active = pending.firstOrNull { it.status == DlStatus.Downloading }
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(
                when {
                    active != null -> "Downloading"
                    DownloadManager.waitingForWifi -> "Waiting for Wi-Fi"
                    else -> "Waiting to download"
                }
            )
            .setContentText((active ?: pending.firstOrNull())?.title)
            .setSubText(if (pending.size > 1) "${pending.size} left" else null)
            .setProgress(if (active != null) 100 else 0, ((active?.progress ?: 0f) * 100).toInt(), false)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /**
     * Android 15+ limits dataSync services to some hours a day, for apps that target it (this one targets 33):
     * stop in time rather than be crashed. Queued downloads resume when the app is next opened.
     */
    fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) wakeLock.release()
    }

    override fun onDestroy() {
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }
}
