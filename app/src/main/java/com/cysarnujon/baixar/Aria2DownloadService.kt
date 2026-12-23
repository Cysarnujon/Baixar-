package com.cysarnujon.baixar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Runs aria2c as a foreground service so a direct-file download can continue
 * after the Activity is no longer visible. Only direct, non-DRM media URLs
 * accepted by MediaSourceRegistry are allowed.
 */
class Aria2DownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var runningProcess: Process? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        val fileName = intent?.getStringExtra(EXTRA_FILE_NAME).orEmpty()
        val mimeType = intent?.getStringExtra(EXTRA_MIME_TYPE).orEmpty()
        val subpasta = intent?.getStringExtra(EXTRA_SUBPASTA)?.takeIf { it.isNotBlank() }
        val descriptor = MediaSourceRegistry.resolveDirectMedia(url)

        if (descriptor == null || fileName.isBlank() || mimeType.isBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Preparando aria2c…", 0, true))

        serviceScope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    downloadAndSave(url, fileName, mimeType, subpasta)
                }
                updateNotification("Download concluído: $fileName", 100, false)
            } catch (error: Exception) {
                val fallbackQueued = runCatching { enqueueDownloadManagerFallback(url, fileName, mimeType, subpasta) }.isSuccess
                val message = if (fallbackQueued) {
                    "aria2c não concluiu; DownloadManager assumiu o download."
                } else {
                    "Falha no download: ${error.message ?: "erro desconhecido"}"
                }
                updateNotification(message, 0, false)
            } finally {
                runningProcess = null
                stopForeground(false)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun downloadAndSave(url: String, fileName: String, mimeType: String, subpasta: String?): String {
        val executable = installExecutable()
        val caBundle = createCaBundle()
        val outputDir = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir, "aria2").apply {
            if (!exists() && !mkdirs()) throw IllegalStateException("Não foi possível criar a pasta temporária.")
        }
        val safeName = fileName.replace(Regex("""[/\\:*?"<>|]"""), "_").take(120)
        val args = mutableListOf(
            executable.absolutePath,
            "--check-certificate=true",
            "--ca-certificate=${caBundle.absolutePath}",
            "--summary-interval=1",
            "--console-log-level=notice",
            "--enable-color=false",
            "--file-allocation=none",
            "--allow-overwrite=true",
            "--auto-file-renaming=false",
            "--continue=true",
            "-x=8",
            "-s=8",
            "-k=1M"
        )
        val dns = readDnsServers()
        if (dns.isNotEmpty()) {
            args += "--async-dns=true"
            args += "--async-dns-server=${dns.joinToString(",")}"
        }
        args += listOf("-d", outputDir.absolutePath, "-o", safeName, url)

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        runningProcess = process
        val progressPattern = Regex("""(?<!\d)(\d{1,3})%""")
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val match = progressPattern.find(line)
                val progress = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (progress != null) {
                    updateNotification("Baixando com aria2c: $progress%", progress.coerceIn(0, 100), true)
                }
            }
        }
        val exitCode = process.waitFor()
        if (exitCode != 0) throw IllegalStateException("aria2c encerrou com código $exitCode.")
        val downloaded = File(outputDir, safeName)
        if (!downloaded.isFile || downloaded.length() <= 0L) {
            throw IllegalStateException("O aria2c terminou sem gerar o arquivo.")
        }
        val saved = publishToDownloads(downloaded, mimeType, subpasta)
        downloaded.delete()
        return saved
    }

    private fun enqueueDownloadManagerFallback(url: String, fileName: String, mimeType: String, subpasta: String?) {
        val request = android.app.DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(fileName)
            setDescription("Download retomado pelo DownloadManager do Android")
            setMimeType(mimeType)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(false)
            setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                if (subpasta != null) "Baixar/$subpasta/$fileName" else "Baixar/$fileName"
            )
        }
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        manager.enqueue(request)
    }

    private fun installExecutable(): File {
        val target = File(File(filesDir, "bin"), "aria2c").apply {
            parentFile?.mkdirs()
        }
        if (!target.exists() || target.length() == 0L) {
            assets.open(ASSET_PATH).use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }
        if (!target.setExecutable(true, true) && !target.canExecute()) {
            throw IllegalStateException("O Android não permitiu executar o aria2c.")
        }
        return target
    }

    /**
     * aria2's Android build uses OpenSSL. Android stores trusted CA certificates
     * in a directory rather than the usual Unix CA bundle, so combine the
     * system certificates instead of disabling TLS verification.
     */
    private fun createCaBundle(): File {
        val target = File(filesDir, "aria2-ca-bundle.pem")
        val certDirs = listOf(
            File("/apex/com.android.conscrypt/cacerts"),
            File("/system/etc/security/cacerts")
        )
        val certificates = certDirs.flatMap { dir ->
            dir.listFiles()?.filter { it.isFile } ?: emptyList()
        }.distinctBy { it.name }
        if (certificates.isEmpty()) {
            throw IllegalStateException("Certificados HTTPS do Android não foram encontrados.")
        }
        FileOutputStream(target).use { output ->
            certificates.forEach { cert ->
                runCatching { cert.inputStream().use { it.copyTo(output) } }
            }
        }
        if (target.length() == 0L) throw IllegalStateException("Não foi possível preparar os certificados HTTPS.")
        return target
    }

    private fun readDnsServers(): List<String> {
        return listOf("net.dns1", "net.dns2", "net.dns3", "net.dns4").mapNotNull { key ->
            runCatching {
                val process = ProcessBuilder("getprop", key).start()
                val value = process.inputStream.bufferedReader().use { it.readText().trim() }
                process.waitFor()
                value.takeIf { it.isNotBlank() }
            }.getOrNull()
        }.distinct()
    }

    private fun publishToDownloads(source: File, mimeType: String, subpasta: String?): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Baixar" + (subpasta?.let { "/$it" } ?: ""))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Não foi possível criar o arquivo em Downloads.")
            try {
                contentResolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Não foi possível gravar o arquivo.")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } catch (error: Exception) {
                contentResolver.delete(uri, null, null)
                throw error
            }
            return "Downloads/Baixar/" + (subpasta?.let { "$it/" } ?: "") + source.name
        }

        @Suppress("DEPRECATION")
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            if (subpasta != null) "Baixar/$subpasta" else "Baixar"
        ).apply { mkdirs() }
        val destination = File(directory, source.name)
        source.copyTo(destination, overwrite = true)
        MediaScannerConnection.scanFile(this, arrayOf(destination.absolutePath), arrayOf(mimeType), null)
        return destination.absolutePath
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads aria2c", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(message: String, progress: Int, ongoing: Boolean): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationCompat.Builder(this, CHANNEL_ID)
        } else {
            NotificationCompat.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Baixar")
            .setContentText(message)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setProgress(100, progress, progress <= 0)
            .build()
    }

    private fun updateNotification(message: String, progress: Int, ongoing: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message, progress, ongoing))
    }

    override fun onDestroy() {
        runningProcess?.destroy()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "aria2_downloads"
        private const val NOTIFICATION_ID = 2402
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_FILE_NAME = "extra_file_name"
        private const val EXTRA_MIME_TYPE = "extra_mime_type"
        private const val EXTRA_SUBPASTA = "extra_subpasta"
        private const val ASSET_PATH = "aria2/aria2c-arm64"

        fun isSupported(context: Context): Boolean {
            if (!Build.SUPPORTED_ABIS.contains("arm64-v8a")) return false
            return runCatching { context.assets.open(ASSET_PATH).close(); true }.getOrDefault(false)
        }

        fun start(context: Context, url: String, media: DirectMediaDescriptor, subpasta: String? = null) {
            val intent = Intent(context, Aria2DownloadService::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_FILE_NAME, media.fileName)
                putExtra(EXTRA_MIME_TYPE, media.mimeType)
                putExtra(EXTRA_SUBPASTA, subpasta)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
