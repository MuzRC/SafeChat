package com.muzrc.safechat.updater

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.muzrc.safechat.R
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ApkDownloadService : Service() {

    private val executor = Executors.newSingleThreadExecutor()
    private val isCancelled = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY
        if (action == ACTION_CANCEL) {
            isCancelled.set(true)
            sendProgressBroadcast(
                STATUS_CANCELLED,
                0,
                getString(R.string.updater_status_cancelled),
                null
            )
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_START) {
            val urlStr = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
            val version = intent.getStringExtra(EXTRA_VERSION) ?: "latest"
            isCancelled.set(false)
            isDownloading = true

            val notif = buildNotification(getString(R.string.updater_notif_downloading, version), 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIF_ID, notif)
            }

            acquireLocks()
            executor.execute {
                downloadApk(urlStr, version)
            }
        }
        return START_NOT_STICKY
    }

    private fun downloadApk(initialUrl: String, version: String) {
        val tempFile = File(UpdateManager.getUpdatesDir(this), "safechat_v$version.apk.tmp")
        val finalFile = File(UpdateManager.getUpdatesDir(this), "safechat_v$version.apk")
        try {
            UpdateManager.clearOldApks(this)
            var currentUrl = initialUrl
            var conn: HttpURLConnection? = null
            var redirects = 0

            while (redirects < 6) {
                val url = URL(currentUrl)
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) throw Exception("Empty redirect")
                    currentUrl = location
                    redirects++
                } else {
                    break
                }
            }

            if (conn == null || conn.responseCode !in 200..299) {
                throw Exception("Download failed")
            }

            val totalBytes = conn.contentLengthLong
            var downloaded = 0L
            var lastNotifyTime = 0L

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (isCancelled.get()) {
                            output.flush()
                            tempFile.delete()
                            conn.disconnect()
                            return
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyTime >= 400L) {
                            lastNotifyTime = now
                            val pct = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else 0
                            updateNotification(
                                getString(R.string.updater_notif_progress, version, pct),
                                pct
                            )
                            sendProgressBroadcast(
                                STATUS_PROGRESS,
                                pct,
                                getString(R.string.updater_status_progress, pct),
                                null
                            )
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            UpdateManager.clearOldApks(this, keepFileName = finalFile.name)
            updateNotification(getString(R.string.updater_notif_done), 100)
            sendProgressBroadcast(
                STATUS_DONE,
                100,
                getString(R.string.updater_status_done),
                finalFile.absolutePath
            )

            // Auto-install satu kali secara tidak menyekat
            ApkInstaller.tryAutoInstallOnce(this, finalFile)
        } catch (_: Exception) {
            if (tempFile.exists()) tempFile.delete()
            sendProgressBroadcast(
                STATUS_ERROR,
                0,
                getString(R.string.updater_status_error),
                null
            )
        } finally {
            isDownloading = false
            releaseLocks()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun acquireLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SafeChat:ApkDownloadWakeLock").apply {
            setReferenceCounted(false)
            acquire(15 * 60 * 1000L)
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm.createWifiLock(mode, "SafeChat:ApkDownloadWifiLock").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {}
        try {
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {}
        wakeLock = null
        wifiLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.updater_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String, progress: Int): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setProgress(100, progress, progress == 0)
            .build()
    }

    private fun updateNotification(text: String, progress: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text, progress))
    }

    private fun sendProgressBroadcast(status: String, progress: Int, message: String, apkPath: String?) {
        val intent = Intent(ACTION_PROGRESS).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS, status)
            putExtra(EXTRA_PROGRESS, progress)
            putExtra(EXTRA_MESSAGE, message)
            if (apkPath != null) putExtra(EXTRA_APK_PATH, apkPath)
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        isDownloading = false
        releaseLocks()
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.muzrc.safechat.action.DOWNLOAD_START"
        const val ACTION_CANCEL = "com.muzrc.safechat.action.DOWNLOAD_CANCEL"
        const val ACTION_PROGRESS = "com.muzrc.safechat.action.DOWNLOAD_PROGRESS"

        const val EXTRA_URL = "extra_url"
        const val EXTRA_VERSION = "extra_version"
        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_PROGRESS = "extra_progress"
        const val EXTRA_MESSAGE = "extra_message"
        const val EXTRA_APK_PATH = "extra_apk_path"

        const val STATUS_PROGRESS = "progress"
        const val STATUS_DONE = "done"
        const val STATUS_ERROR = "error"
        const val STATUS_CANCELLED = "cancelled"

        private const val CHANNEL_ID = "safechat_updater_channel"
        private const val NOTIF_ID = 4102

        @Volatile
        var isDownloading: Boolean = false
    }
}
