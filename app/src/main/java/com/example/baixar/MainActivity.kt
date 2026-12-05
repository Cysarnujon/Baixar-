package com.cysarnujon.baixar

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var etUrl: EditText
    private lateinit var rbMp3: RadioButton
    private lateinit var btnDownload: Button
    private lateinit var btnUpdate: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView

    private var isInitialized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setContentView(R.layout.activity_main)

            etUrl = findViewById(R.id.etUrl)
            rbMp3 = findViewById(R.id.rbMp3)
            btnDownload = findViewById(R.id.btnDownload)
            btnUpdate = findViewById(R.id.btnUpdate)
            progressBar = findViewById(R.id.progressBar)
            tvStatus = findViewById(R.id.tvStatus)

            btnDownload.setOnClickListener {
                val url = etUrl.text.toString().trim()
                if (url.isEmpty()) {
                    tvStatus.text = "Cole um link válido antes de baixar."
                    return@setOnClickListener
                }

                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                        100
                    )
                    return@setOnClickListener
                }

                startDownload(url, rbMp3.isChecked)
            }

            btnUpdate.setOnClickListener {
                updateExtractor()
            }
        } catch (t: Throwable) {
            val errorView = TextView(this).apply {
                setPadding(32, 64, 32, 32)
                text = "Erro ao abrir tela:\n${t.javaClass.simpleName}: ${t.message}"
            }
            setContentView(errorView)
        }
    }

    private suspend fun ensureInitialized() {
        if (!isInitialized) {
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
                isInitialized = true
            }
        }
    }

    private fun resolveSpotifyQuery(spotifyUrl: String): String? {
        return try {
            val conn = (URL(spotifyUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            val html = conn.inputStream.bufferedReader().use { it.readText() }
            val titleMatch = Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)

            val raw = titleMatch
                ?.replace("&amp;", "&")
                ?.replace("&#x27;", "'")
                ?.replace("&quot;", "\"")
                ?.replace(" | Spotify", "")
                ?.replace(" - song and lyrics by ", " ")
                ?.replace(" - song by ", " ")
                ?.replace(" - música e letra de ", " ")
                ?.replace(" - música de ", " ")
                ?.trim()

            if (!raw.isNullOrBlank() && !raw.equals("Spotify", ignoreCase = true)) {
                raw
            } else {
                val oembedUrl = "https://open.spotify.com/oembed?url=" +
                    URLEncoder.encode(spotifyUrl, "UTF-8")
                val json = URL(oembedUrl).readText()
                Regex("\"title\"\\s*:\\s*\"(.*?)\"")
                    .find(json)?.groupValues?.get(1)?.trim()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun startDownload(url: String, asMp3: Boolean) {
        setBusy(true)
        progressBar.progress = 0
        tvStatus.text = "Preparando motor de download..."

        lifecycleScope.launch {
            try {
                ensureInitialized()

                val savedNames = withContext(Dispatchers.IO) {
                    val targetInput = if (url.contains("open.spotify.com") || url.contains("spotify.link")) {
                        if (url.contains("/playlist/") || url.contains("/album/")) {
                            throw IllegalArgumentException("Cole o link de uma música específica do Spotify (não playlist/álbum).")
                        }
                        runOnUiThread { tvStatus.text = "Lendo música do Spotify..." }
                        val query = resolveSpotifyQuery(url)
                            ?: throw IllegalStateException("Não foi possível ler o nome dessa faixa no Spotify.")
                        runOnUiThread { tvStatus.text = "Buscando equivalente: $query" }
                        "ytsearch1:$query"
                    } else {
                        url
                    }

                    val tempDir = File(cacheDir, "temp_dl").apply {
                        if (exists()) deleteRecursively()
                        mkdirs()
                    }

                    val request = YoutubeDLRequest(targetInput).apply {
                        addOption("-o", "${tempDir.absolutePath}/%(title)s.%(ext)s")
                        addOption("--no-mtime")
                        addOption("--restrict-filenames")

                        if (asMp3) {
                            addOption("-x")
                            addOption("--audio-format", "mp3")
                            addOption("--audio-quality", "0")
                        } else {
                            addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                        }
                    }

                    YoutubeDL.getInstance().execute(request, null) { progress, _, line ->
                        runOnUiThread {
                            progressBar.progress = progress.toInt().coerceIn(0, 100)
                            tvStatus.text = if (progress >= 0) {
                                "Baixando: ${progress.toInt()}%\n$line"
                            } else {
                                "Processando...\n$line"
                            }
                        }
                    }

                    val files = tempDir.listFiles()?.filter { it.isFile } ?: emptyList()
                    files.map { file ->
                        saveToDownloads(file)
                        file.name
                    }.also {
                        tempDir.deleteRecursively()
                    }
                }

                progressBar.progress = 100
                tvStatus.text = if (savedNames.isNotEmpty()) {
                    "Concluído! Salvo em Downloads/Baixar:\n${savedNames.joinToString("\n")}"
                } else {
                    "Concluído, mas nenhum arquivo foi encontrado."
                }
            } catch (t: Throwable) {
                tvStatus.text = "Erro ao baixar:\n${t.javaClass.simpleName}: ${t.message}"
            } finally {
                setBusy(false)
            }
        }
    }

    private fun saveToDownloads(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val ext = file.extension.lowercase()
            val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: if (ext == "mp3") "audio/mpeg" else "video/mp4"

            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Baixar")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }

            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Não foi possível criar arquivo em Downloads")

            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            val downloadDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Baixar"
            ).apply { if (!exists()) mkdirs() }
            file.copyTo(File(downloadDir, file.name), overwrite = true)
        }
    }

    private fun updateExtractor() {
        setBusy(true)
        tvStatus.text = "Atualizando yt-dlp..."

        lifecycleScope.launch {
            try {
                ensureInitialized()
                val status = withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().updateYoutubeDL(
                        applicationContext,
                        YoutubeDL.UpdateChannel._STABLE
                    )
                }
                tvStatus.text = "Atualização finalizada: $status"
            } catch (t: Throwable) {
                tvStatus.text = "Erro ao atualizar:\n${t.javaClass.simpleName}: ${t.message}"
            } finally {
                setBusy(false)
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        btnDownload.isEnabled = !busy
        btnUpdate.isEnabled = !busy
    }
}
