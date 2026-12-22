package com.droidshift.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.droidshift.MainActivity
import com.droidshift.bridge.FwPrepBridge
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class FirmwareDownloadService : Service() {
    companion object {
        const val CHANNEL_ID = "droidshift_dl_channel"
        const val NOTIF_ID = 1001
        const val ACTION_START = "ACTION_START"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val ACTION_CANCEL = "ACTION_CANCEL"
        const val BROADCAST_PROGRESS = "com.droidshift.DOWNLOAD_PROGRESS"

        @Volatile var isPaused = false
        @Volatile var isCancelled = false
        @Volatile var isRunning = false
        var currentUrl = ""
        var currentTitle = ""
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL_ID, "Загрузка прошивок DroidShift", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val url = intent.getStringExtra("url") ?: return START_NOT_STICKY
                val title = intent.getStringExtra("title") ?: "Прошивка Android"
                if (isRunning && currentUrl == url && isPaused) {
                    isPaused = false
                    startDownloadWorker()
                    return START_STICKY
                }
                isCancelled = false
                isPaused = false
                currentUrl = url
                currentTitle = title
                startForegroundCompat("Подготовка к загрузке $title...", 0, true)
                startDownloadWorker()
            }
            ACTION_PAUSE -> {
                isPaused = true
                sendStatus("⏸ Загрузка на паузе ($currentTitle)", -1)
                updateNotification("На паузе: $currentTitle", 0, false, paused = true)
            }
            ACTION_RESUME -> {
                if (isPaused && currentUrl.isNotEmpty()) {
                    isPaused = false
                    startDownloadWorker()
                }
            }
            ACTION_CANCEL -> {
                isCancelled = true
                isPaused = false
                isRunning = false
                File(File(filesDir, "firmware_cache"), "active_ota.zip").delete()
                sendStatus("❌ Загрузка отменена пользователем", -1)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startDownloadWorker() {
        if (isRunning) return
        isRunning = true
        thread {
            try {
                val cacheDir = File(filesDir, "firmware_cache").apply { mkdirs() }
                val outFile = File(cacheDir, "active_ota.zip")
                var downloaded = if (outFile.exists()) outFile.length() else 0L

                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    if (downloaded > 0) setRequestProperty("Range", "bytes=$downloaded-")
                }

                val code = conn.responseCode
                if (code == 416) {
                    // Файл уже полностью скачан
                    downloaded = outFile.length()
                } else {
                    val append = (code == 206)
                    if (!append) downloaded = 0L
                    val contentLen = conn.contentLengthLong
                    val totalBytes = if (contentLen > 0) downloaded + contentLen else -1L
                    var lastReport = 0L

                    conn.inputStream.use { input ->
                        FileOutputStream(outFile, append).use { output ->
                            val buf = ByteArray(65536)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (isCancelled || isPaused) break
                                output.write(buf, 0, read)
                                downloaded += read

                                if (downloaded - lastReport > 5_000_000L) {
                                    lastReport = downloaded
                                    val mb = downloaded / (1024 * 1024)
                                    val totalMb = if (totalBytes > 0) totalBytes / (1024 * 1024) else 0
                                    val pct = if (totalBytes > 0) ((downloaded * 100) / totalBytes).toInt() else 0
                                    val msg = if (totalMb > 0) "⬇️ $currentTitle: $mb / $totalMb МБ ($pct%)" else "⬇️ $currentTitle: $mb МБ..."
                                    updateNotification(msg, pct, totalBytes <= 0, paused = false)
                                    sendStatus(msg, pct)
                                }
                            }
                        }
                    }
                }

                isRunning = false
                if (isCancelled || isPaused) return@thread

                updateNotification("⚙️ Распаковка payload.bin ядром Rust...", 100, true, paused = false)
                sendStatus("⚙️ Загрузка завершена! Распаковка ядром Rust...", 100)

                val res = FwPrepBridge.extractFirmwareZip(outFile.absolutePath, File(filesDir, "rootfs_extracted").absolutePath, object : FwPrepBridge.ExtractCallback {
                    override fun onProgress(status: String) { sendStatus(status, 100) }
                })
                sendStatus("✅ Готово!\n$res\nНажмите «▶️ Запустить ОС»!", -1)
                updateNotification("✅ $currentTitle готова к запуску!", 100, false, paused = false)
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            } catch (e: Exception) {
                isRunning = false
                if (!isCancelled && !isPaused) {
                    sendStatus("❌ Ошибка сети (нажмите Продолжить для докачки): ${e.message}", -1)
                    updateNotification("Ошибка загрузки (нажмите Продолжить)", 0, false, paused = true)
                }
            }
        }
    }

    private fun startForegroundCompat(text: String, progress: Int, indeterminate: Boolean) {
        val notif = buildNotification(text, progress, indeterminate, paused = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String, progress: Int, indeterminate: Boolean, paused: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text, progress, indeterminate, paused))
    }

    private fun buildNotification(text: String, progress: Int, indeterminate: Boolean, paused: Boolean): android.app.Notification {
        val openIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        val toggleLabel = if (paused) "▶️ Продолжить" else "⏸ Пауза"
        val togglePi = PendingIntent.getService(this, 1, Intent(this, FirmwareDownloadService::class.java).apply { action = toggleAction }, PendingIntent.FLAG_IMMUTABLE)
        val cancelPi = PendingIntent.getService(this, 2, Intent(this, FirmwareDownloadService::class.java).apply { action = ACTION_CANCEL }, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("DroidShift • Загрузка ОС")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .addAction(0, toggleLabel, togglePi)
            .addAction(0, "❌ Отмена", cancelPi)
            .build()
    }

    private fun sendStatus(msg: String, pct: Int) {
        sendBroadcast(Intent(BROADCAST_PROGRESS).apply {
            setPackage(packageName)
            putExtra("msg", msg)
            putExtra("pct", pct)
        })
    }
}
