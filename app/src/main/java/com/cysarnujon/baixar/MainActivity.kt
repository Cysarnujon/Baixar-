package com.cysarnujon.baixar

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : Activity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var engineReady = false
    private var isDownloading = false

    private lateinit var urlInput: EditText
    private lateinit var btnPaste: Button
    private lateinit var btnClear: Button
    private lateinit var btnOpenSpotify: Button
    private lateinit var btnMp4: Button
    private lateinit var btnMp3: Button
    private lateinit var btnUpdate: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var btnRetry: Button
    private lateinit var historicoBox: LinearLayout
    private var ultimoAudioOnly: Boolean? = null
    private var ultimaUriSalva: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        mostrarHistorico()
        handleShareIntent(intent)
        initEngine()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun buildUi() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        val title = TextView(this).apply {
            text = "Baixar por link"
            textSize = 24f
            setPadding(0, 0, 0, dp(6))
        }

        val subtitle = TextView(this).apply {
            text = "YouTube: baixe vídeos em MP4 ou áudio em MP3. Spotify: abra links de músicas, álbuns e playlists no aplicativo oficial."
            textSize = 14f
            setPadding(0, 0, 0, dp(16))
        }

        urlInput = EditText(this).apply {
            hint = "Cole um link do YouTube ou Spotify..."
            setSingleLine(false)
            maxLines = 3
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.parseColor("#EFEFEF"))
            setTextColor(Color.BLACK)
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(16))
        }

        btnPaste = Button(this).apply {
            text = "Colar link"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { pasteFromClipboard() }
        }

        btnClear = Button(this).apply {
            text = "Limpar"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener { urlInput.setText("") }
        }

        actionRow.addView(btnPaste)
        actionRow.addView(btnClear)

        btnOpenSpotify = Button(this).apply {
            text = "Abrir link do Spotify"
            setBackgroundColor(Color.parseColor("#1DB954"))
            setTextColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
            setOnClickListener { openSpotifyLink() }
        }

        btnMp4 = Button(this).apply {
            text = "Baixar Vídeo (MP4)"
            isEnabled = false
            setBackgroundColor(Color.parseColor("#1976D2"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            setOnClickListener { startDownload(audioOnly = false) }
        }

        btnMp3 = Button(this).apply {
            text = "Baixar Áudio (MP3)"
            isEnabled = false
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
            setOnClickListener { startDownload(audioOnly = true) }
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        statusText = TextView(this).apply {
            text = "Inicializando motor de download..."
            textSize = 14f
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(20))
        }

        btnUpdate = Button(this).apply {
            text = "Atualizar motor (yt-dlp)"
            isEnabled = false
            setOnClickListener { updateEngine() }
        }

        btnRetry = Button(this).apply {
            text = "Tentar de novo"
            visibility = android.view.View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener {
                visibility = android.view.View.GONE
                ultimoAudioOnly?.let { startDownload(it) }
            }
        }

        val historicoTitulo = TextView(this).apply {
            text = "Histórico"
            textSize = 20f
            setPadding(0, dp(24), 0, dp(8))
        }

        historicoBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(urlInput)
        root.addView(actionRow)
        root.addView(btnOpenSpotify)
        root.addView(btnMp4)
        root.addView(btnMp3)
        root.addView(progressBar)
        root.addView(statusText)
        root.addView(btnUpdate)
        root.addView(btnRetry)
        root.addView(historicoTitulo)
        root.addView(historicoBox)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrEmpty()) {
                urlInput.setText(MediaSourceRegistry.extractUrl(sharedText) ?: sharedText)
            }
        }
    }

    private fun openSpotifyLink() {
        val rawUrl = urlInput.text.toString().trim()
        if (!SpotifyLinkHandler.isSpotifyLink(rawUrl)) {
            statusText.text = "Cole um link válido do Spotify primeiro."
            return
        }

        try {
            SpotifyLinkHandler.open(this, rawUrl)
            statusText.text = "Abrindo conteúdo no Spotify..."
        } catch (e: Exception) {
            statusText.text = "Não foi possível abrir o link: ${e.message}"
        }
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        if (clip != null && clip.itemCount > 0) {
            val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
            if (!text.isNullOrEmpty()) {
                urlInput.setText(text)
            }
        }
    }

    private fun initEngine() {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                }
                engineReady = true
                setControlsEnabled(true)
                statusText.text = "Pronto! Cole o link e escolha MP4 ou MP3."
                // Mantem o yt-dlp atualizado sozinho (o YouTube quebra versoes velhas).
                scope.launch(Dispatchers.IO) {
                    runCatching { YoutubeDL.getInstance().updateYoutubeDL(applicationContext) }
                }
            } catch (e: Exception) {
                statusText.text = "Erro ao iniciar motor: ${e.message}"
            }
        }
    }

    private fun updateEngine() {
        if (!engineReady || isDownloading) return
        setControlsEnabled(false)
        statusText.text = "Atualizando yt-dlp..."
        scope.launch {
            try {
                val status = withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                }
                statusText.text = "Atualização concluída: $status"
            } catch (e: Exception) {
                statusText.text = "Não foi possível atualizar: ${e.message}"
            } finally {
                setControlsEnabled(true)
            }
        }
    }

    private fun setControlsEnabled(enabled: Boolean) {
        btnMp4.isEnabled = enabled && engineReady
        btnMp3.isEnabled = enabled && engineReady
        btnUpdate.isEnabled = enabled && engineReady
    }

    private fun startDownload(audioOnly: Boolean) {
        val rawUrl = MediaSourceRegistry.extractUrl(urlInput.text.toString())
            ?: urlInput.text.toString().trim()
        if (rawUrl.isEmpty()) {
            statusText.text = "Cole um link primeiro."
            return
        }

        if (SpotifyLinkHandler.isSpotifyLink(rawUrl)) {
            statusText.text = "Este é um link do Spotify. Use \"Abrir link do Spotify\". O aplicativo oficial não libera a conversão de faixas protegidas para MP3."
            return
        }

        if (!MediaSourceRegistry.isYouTubeUrl(rawUrl)) {
            val directMedia = MediaSourceRegistry.resolveDirectMedia(rawUrl)
            if (directMedia == null) {
                statusText.text = "Esta fonte ainda não possui um conector compatível. O Baixar aceita links diretos de arquivos de vídeo/áudio; páginas de streaming protegidas não são convertidas."
                return
            }
            if ((directMedia.kind == MediaKind.AUDIO) != audioOnly) {
                statusText.text = if (audioOnly) {
                    "O link informado é um vídeo. Escolha MP4 para baixá-lo."
                } else {
                    "O link informado é um áudio. Escolha MP3/áudio para baixá-lo."
                }
                return
            }
            startDirectDownload(rawUrl, directMedia)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 101)
            statusText.text = "Permita o acesso ao armazenamento e toque no botão novamente."
            return
        }

        isDownloading = true
        setControlsEnabled(false)
        progressBar.progress = 0
        statusText.text = if (audioOnly) "Preparando áudio MP3..." else "Preparando vídeo MP4..."

        scope.launch {
            val workDir = File(cacheDir, "dl_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    val request = YoutubeDLRequest(rawUrl).apply {
                        addOption("--no-playlist")
                        addOption("--windows-filenames")
                        addOption("-o", "${workDir.absolutePath}/%(title).80B.%(ext)s")
                        if (audioOnly) {
                            addOption("-x")
                            addOption("--audio-format", "mp3")
                            addOption("--audio-quality", "0")
                        } else {
                            addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                            addOption("--merge-output-format", "mp4")
                        }
                    }

                    try {
                        YoutubeDL.getInstance().execute(request, null) { progress, etaInSeconds, _ ->
                        runOnUiThread {
                            if (progress >= 0f) {
                                progressBar.progress = progress.toInt().coerceIn(0, 100)
                                statusText.text = "Baixando: ${progress.toInt()}% (restante: ${etaInSeconds}s)"
                            } else {
                                statusText.text = "Processando / convertendo..."
                            }
                        }
                        }
                    } catch (primeiraFalha: Exception) {
                        // YouTube recusou (ex.: HTTP 400): atualiza o motor e tenta
                        // uma vez com outros clientes do player.
                        runCatching { YoutubeDL.getInstance().updateYoutubeDL(applicationContext) }
                        val retry = YoutubeDLRequest(rawUrl).apply {
                            addOption("--no-playlist")
                            addOption("--windows-filenames")
                            addOption("--extractor-args", "youtube:player_client=android,ios,web")
                            addOption("-o", "${workDir.absolutePath}/%(title).80B.%(ext)s")
                            if (audioOnly) {
                                addOption("-x")
                                addOption("--audio-format", "mp3")
                                addOption("--audio-quality", "0")
                            } else {
                                addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                                addOption("--merge-output-format", "mp4")
                            }
                        }
                        YoutubeDL.getInstance().execute(retry, null) { progress, etaInSeconds, _ ->
                            runOnUiThread {
                                if (progress >= 0f) {
                                    progressBar.progress = progress.toInt().coerceIn(0, 100)
                                    statusText.text = "Baixando: ${progress.toInt()}% (restante: ${etaInSeconds}s)"
                                } else {
                                    statusText.text = "Processando / convertendo..."
                                }
                            }
                        }
                    }

                    val outputFile = workDir.listFiles()?.firstOrNull { it.isFile && it.length() > 0 }
                        ?: throw IllegalStateException("Nenhum arquivo foi gerado.")

                    saveToDownloads(outputFile, audioOnly)
                }

                progressBar.progress = 100
                statusText.text = "Concluído! Salvo em:\n$savedPath"
                Historico.adicionar(
                    this@MainActivity,
                    ItemHistorico(
                        link = rawUrl,
                        nomeArquivo = savedPath.substringAfterLast('/'),
                        dataMillis = System.currentTimeMillis(),
                        ondeSalvou = savedPath,
                        uri = ultimaUriSalva,
                        mimeType = if (audioOnly) "audio/mpeg" else "video/mp4"
                    )
                )
                mostrarHistorico()
            } catch (e: Exception) {
                statusText.text = mensagemErroCurta(e)
                ultimoAudioOnly = audioOnly
                btnRetry.visibility = android.view.View.VISIBLE
            } finally {
                workDir.deleteRecursively()
                isDownloading = false
                setControlsEnabled(true)
            }
        }
    }

    private fun mensagemErroCurta(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("Precondition check failed") || msg.contains("HTTP Error 400") ->
                "O YouTube recusou o download agora. Toque em Tentar de novo."
            msg.contains("HTTP Error 403") || msg.contains("Sign in to confirm") ->
                "O YouTube bloqueou este download. Toque em Tentar de novo mais tarde."
            msg.contains("Video unavailable") || msg.contains("Private video") ->
                "Este video nao esta disponivel ou e privado."
            else -> "Nao foi possivel baixar. Toque em Tentar de novo."
        }
    }

    private fun startDirectDownload(rawUrl: String, media: DirectMediaDescriptor) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 101)
            statusText.text = "Permita o acesso ao armazenamento e toque no botão novamente."
            return
        }

        if (Aria2DownloadService.isSupported(this)) {
            try {
                Aria2DownloadService.start(this, rawUrl, media)
                registrarDireto(rawUrl, media)
                statusText.text = "Download enviado ao aria2c. Ele continuará em segundo plano e mostrará o progresso nas notificações."
                progressBar.progress = 0
                return
            } catch (e: Exception) {
                statusText.text = "Não foi possível iniciar o aria2c; tentando o DownloadManager: ${e.message}"
            }
        }

        try {
            val request = DownloadManager.Request(android.net.Uri.parse(rawUrl)).apply {
                setTitle(media.fileName)
                setDescription("Baixando arquivo de mídia autorizado")
                setMimeType(media.mimeType)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Baixar/" + media.fileName)
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)
            registrarDireto(rawUrl, media)
            progressBar.progress = 0
            statusText.text = "Download adicionado à fila do Android. Veja o andamento nas notificações.\nArquivo: Downloads/Baixar/" + media.fileName + "\nID: " + downloadId
        } catch (e: Exception) {
            statusText.text = "Não foi possível iniciar o download: " + e.message
        }
    }

    private fun saveToDownloads(sourceFile: File, audioOnly: Boolean): String {
        val mimeType = if (audioOnly) "audio/mpeg" else "video/mp4"
        val fileName = sourceFile.name

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Baixar")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Falha ao criar arquivo em Downloads.")

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Falha ao gravar arquivo.")

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }

            ultimaUriSalva = uri.toString()
            return "Downloads/Baixar/$fileName"
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Baixar"
            ).apply { mkdirs() }

            val destFile = File(downloadsDir, fileName)
            sourceFile.copyTo(destFile, overwrite = true)
            MediaScannerConnection.scanFile(this, arrayOf(destFile.absolutePath), arrayOf(mimeType), null)
            ultimaUriSalva = Uri.fromFile(destFile).toString()
            return destFile.absolutePath
        }
    }

    private fun registrarDireto(rawUrl: String, media: DirectMediaDescriptor) {
        Historico.adicionar(
            this,
            ItemHistorico(
                link = rawUrl,
                nomeArquivo = media.fileName,
                dataMillis = System.currentTimeMillis(),
                ondeSalvou = "Downloads/Baixar/" + media.fileName,
                uri = null,
                mimeType = media.mimeType
            )
        )
        mostrarHistorico()
    }

    private fun mostrarHistorico() {
        if (!::historicoBox.isInitialized) return
        historicoBox.removeAllViews()
        val itens = Historico.listar(this)
        if (itens.isEmpty()) {
            historicoBox.addView(TextView(this).apply {
                text = "Nada baixado ainda. Cole um link acima e toque em baixar; o que baixar aparece aqui."
                textSize = 14f
                setPadding(0, dp(4), 0, dp(12))
            })
            return
        }
        val formato = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
        itens.forEach { item ->
            historicoBox.addView(TextView(this).apply {
                text = item.nomeArquivo
                textSize = 16f
                setPadding(0, dp(10), 0, dp(2))
            })
            historicoBox.addView(TextView(this).apply {
                text = formato.format(Date(item.dataMillis)) + " - " + item.ondeSalvou
                textSize = 12f
                setPadding(0, 0, 0, dp(6))
            })
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun botao(rotulo: String, acao: () -> Unit) = Button(this).apply {
                text = rotulo
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { acao() }
            }
            linha.addView(botao("Abrir") { abrirItem(item) })
            linha.addView(botao("Compartilhar") { compartilharItem(item) })
            linha.addView(botao("Apagar") {
                Historico.remover(this, item)
                mostrarHistorico()
            })
            historicoBox.addView(linha)
        }
    }

    private fun uriDoItem(item: ItemHistorico): Uri? {
        item.uri?.let { return Uri.parse(it) }
        // Download direto: achar o arquivo em Downloads pelo nome.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projecao = arrayOf(MediaStore.MediaColumns._ID)
            val selecao = MediaStore.MediaColumns.DISPLAY_NAME + " = ?"
            contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, projecao, selecao,
                arrayOf(item.nomeArquivo), null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    return android.content.ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, cursor.getLong(0)
                    )
                }
            }
        }
        return null
    }

    private fun abrirItem(item: ItemHistorico) {
        val uri = uriDoItem(item)
        if (uri == null) {
            statusText.text = "Arquivo ainda não achado em Downloads. Se o download acabou de começar, espere terminar."
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) {
            statusText.text = "Não foi possível abrir: " + e.message
        }
    }

    private fun compartilharItem(item: ItemHistorico) {
        val uri = uriDoItem(item)
        if (uri == null) {
            statusText.text = "Arquivo ainda não achado em Downloads. Se o download acabou de começar, espere terminar."
            return
        }
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Compartilhar " + item.nomeArquivo))
        } catch (e: Exception) {
            statusText.text = "Não foi possível compartilhar: " + e.message
        }
    }
}
