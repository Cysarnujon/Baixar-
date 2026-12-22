package com.cysarnujon.baixar

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.VideoView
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var engineReady = false
    private var isDownloading = false
    private var opcoesAbertas = false
    private var historicoExpandido = false

    private lateinit var urlInput: EditText
    private lateinit var btnPaste: Button
    private lateinit var btnClear: Button
    private lateinit var btnBaixar: Button
    private lateinit var opcoesBox: LinearLayout
    private lateinit var btnMp4: Button
    private lateinit var btnMp3: Button
    private lateinit var btnUpdate: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var btnRetry: Button
    private lateinit var historicoBox: LinearLayout
    private lateinit var btnVerTudo: TextView
    private var ultimoAudioOnly: Boolean? = null
    private var ultimaUriSalva: String? = null

    private var videoTocando: VideoView? = null
    private var audioPlayer: MediaPlayer? = null
    private var audioOverlay: TextView? = null
    private val miniaturas = mutableMapOf<String, Bitmap>()

    companion object {
        private val FUNDO = Color.parseColor("#0D1521")
        private val CARTAO = Color.parseColor("#162231")
        private val CAMPO = Color.parseColor("#1E2E42")
        private val BORDA = Color.parseColor("#2B3E55")
        private val TEXTO = Color.parseColor("#F2F6FC")
        private val APAGADO = Color.parseColor("#9FB0C3")
        private val AZUL = Color.parseColor("#2F7CF6")
        private val VERDE = Color.parseColor("#0E9F6E")
        private val ROXO = Color.parseColor("#7C4DFF")
    }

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

    override fun onPause() {
        super.onPause()
        videoTocando?.pause()
        if (audioPlayer?.isPlaying == true) {
            audioPlayer?.pause()
            audioOverlay?.text = "▶"
        }
    }

    override fun onDestroy() {
        pararPlayers()
        super.onDestroy()
        scope.cancel()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).toInt()

    private fun arredondado(cor: Int, raio: Int = 14, borda: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(cor)
            cornerRadius = dp(raio).toFloat()
            if (borda != null) setStroke(dp(1), borda)
        }

    private fun gradiente(cores: IntArray, raio: Int = 14): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cores).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(raio).toFloat()
        }

    private fun botao(
        rotulo: String,
        fundo: GradientDrawable,
        altura: Int = 52,
        tamanhoTexto: Float = 15f
    ): Button = Button(this).apply {
        text = rotulo
        textSize = tamanhoTexto
        setTextColor(TEXTO)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        isAllCaps = true
        background = fundo
        stateListAnimator = null
        setPadding(dp(8), 0, dp(8), 0)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(altura)
        )
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(FUNDO) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }

        // Cabecalho no estilo da foto: icone em gradiente, nome, selo PRO.
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = TextView(this).apply {
            text = "⬇"
            textSize = 30f
            setTextColor(TEXTO)
            gravity = Gravity.CENTER
            background = gradiente(intArrayOf(AZUL, ROXO), 16)
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
        }
        val titulos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        val linhaNome = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        linhaNome.addView(TextView(this).apply {
            text = "Baixar"
            textSize = 27f
            setTextColor(TEXTO)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        linhaNome.addView(TextView(this).apply {
            text = "PRO"
            textSize = 12f
            setTextColor(TEXTO)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = gradiente(intArrayOf(AZUL, ROXO), 7)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(10) }
        })
        titulos.addView(linhaNome)
        titulos.addView(TextView(this).apply {
            text = "Motor yt-dlp"
            textSize = 14f
            setTextColor(APAGADO)
        })
        cabecalho.addView(logo)
        cabecalho.addView(titulos)
        root.addView(cabecalho)

        val divisor = View(this).apply {
            setBackgroundColor(BORDA)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
            ).apply { topMargin = dp(18); bottomMargin = dp(18) }
        }
        root.addView(divisor)

        // Cartao do link: campo + colar/limpar.
        val cartaoLink = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = arredondado(CARTAO, 18, BORDA)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        urlInput = EditText(this).apply {
            hint = "Cole um link do YouTube..."
            setHintTextColor(APAGADO)
            setTextColor(TEXTO)
            textSize = 16f
            setSingleLine(false)
            maxLines = 3
            minHeight = dp(58)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = arredondado(CAMPO, 12, BORDA)
        }
        cartaoLink.addView(urlInput)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        btnPaste = botao("Colar link", arredondado(CAMPO, 12, BORDA), 50, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(6) }
            setOnClickListener { pasteFromClipboard() }
        }
        btnClear = botao("Limpar", arredondado(CAMPO, 12, BORDA), 50, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginStart = dp(6) }
            setOnClickListener { urlInput.setText("") }
        }
        actionRow.addView(btnPaste)
        actionRow.addView(btnClear)
        cartaoLink.addView(actionRow)
        root.addView(cartaoLink)

        // Um botao so: abre a barra com as opcoes MP4/MP3 e recolhe.
        btnBaixar = botao("Baixar  ▾", gradiente(intArrayOf(AZUL, ROXO)), 60, 17f).apply {
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(60)
            ).apply { topMargin = dp(18) }
            setOnClickListener { alternarOpcoes() }
        }
        root.addView(btnBaixar)

        opcoesBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        btnMp4 = botao("▶  Baixar vídeo (MP4)", arredondado(AZUL), 56, 15f).apply {
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { topMargin = dp(10) }
            setOnClickListener { alternarOpcoes(false); startDownload(audioOnly = false) }
        }
        btnMp3 = botao("♪  Baixar áudio (MP3)", arredondado(VERDE), 56, 15f).apply {
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { topMargin = dp(10) }
            setOnClickListener { alternarOpcoes(false); startDownload(audioOnly = true) }
        }
        opcoesBox.addView(btnMp4)
        opcoesBox.addView(btnMp3)
        root.addView(opcoesBox)

        // Estado em cartao, como na foto.
        val cartaoEstado = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = arredondado(CARTAO, 14, BORDA)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        statusText = TextView(this).apply {
            text = "Inicializando motor de download..."
            textSize = 15f
            setTextColor(TEXTO)
        }
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(AZUL)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDA)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6)
            ).apply { topMargin = dp(10) }
        }
        cartaoEstado.addView(statusText)
        cartaoEstado.addView(progressBar)
        root.addView(cartaoEstado)

        btnRetry = botao(
            "Tentar de novo",
            gradiente(intArrayOf(Color.parseColor("#F59E0B"), Color.parseColor("#EF4444"))),
            54, 15f
        ).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                visibility = View.GONE
                ultimoAudioOnly?.let { startDownload(it) }
            }
        }
        root.addView(btnRetry)

        btnUpdate = botao("↻  Atualizar motor (yt-dlp)", arredondado(CARTAO, 14, BORDA), 54, 14f).apply {
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
            ).apply { topMargin = dp(12) }
            setOnClickListener { updateEngine() }
        }
        root.addView(btnUpdate)

        val linhaHistorico = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(26); bottomMargin = dp(12) }
        }
        linhaHistorico.addView(TextView(this).apply {
            text = "Histórico"
            textSize = 22f
            setTextColor(TEXTO)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        btnVerTudo = TextView(this).apply {
            text = "Ver tudo"
            textSize = 15f
            setTextColor(AZUL)
            setPadding(dp(8), dp(6), dp(2), dp(6))
            setOnClickListener {
                historicoExpandido = !historicoExpandido
                mostrarHistorico()
            }
        }
        linhaHistorico.addView(btnVerTudo)
        root.addView(linhaHistorico)

        historicoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(historicoBox)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun alternarOpcoes(abrir: Boolean = !opcoesAbertas) {
        opcoesAbertas = abrir
        opcoesBox.visibility = if (abrir) View.VISIBLE else View.GONE
        btnBaixar.text = if (abrir) "Baixar  ▴" else "Baixar  ▾"
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrEmpty()) {
                urlInput.setText(MediaSourceRegistry.extractUrl(sharedText) ?: sharedText)
            }
        }
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        if (clip != null && clip.itemCount > 0) {
            val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
            if (!text.isNullOrEmpty()) urlInput.setText(text)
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
                statusText.text = "✓  Pronto! Cole o link e toque em Baixar."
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
        val ativo = enabled && engineReady && !isDownloading
        btnBaixar.isEnabled = ativo
        btnMp4.isEnabled = ativo
        btnMp3.isEnabled = ativo
        btnUpdate.isEnabled = ativo
        val alfa = if (ativo) 1f else 0.55f
        btnBaixar.alpha = alfa
        btnMp4.alpha = alfa
        btnMp3.alpha = alfa
        btnUpdate.alpha = alfa
    }

    private fun pedidoYoutube(url: String, audioOnly: Boolean, workDir: File, outroCliente: Boolean) =
        YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--windows-filenames")
            if (outroCliente) addOption("--extractor-args", "youtube:player_client=android,ios,web")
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

    private fun executarPedido(request: YoutubeDLRequest) {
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
    }

    private fun startDownload(audioOnly: Boolean) {
        val rawUrl = MediaSourceRegistry.extractUrl(urlInput.text.toString())
            ?: urlInput.text.toString().trim()
        if (rawUrl.isEmpty()) {
            statusText.text = "Cole um link primeiro."
            return
        }

        if (!MediaSourceRegistry.isYouTubeUrl(rawUrl)) {
            val directMedia = MediaSourceRegistry.resolveDirectMedia(rawUrl)
            if (directMedia == null) {
                statusText.text = "Esta fonte ainda não possui um conector compatível. O Baixar aceita links do YouTube e links diretos de arquivos de vídeo/áudio."
                return
            }
            if ((directMedia.kind == MediaKind.AUDIO) != audioOnly) {
                statusText.text = if (audioOnly) {
                    "O link informado é um vídeo. Escolha MP4 para baixá-lo."
                } else {
                    "O link informado é um áudio. Escolha MP3 para baixá-lo."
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
        btnRetry.visibility = View.GONE
        progressBar.progress = 0
        statusText.text = if (audioOnly) "Preparando áudio MP3..." else "Preparando vídeo MP4..."

        scope.launch {
            val workDir = File(cacheDir, "dl_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    try {
                        executarPedido(pedidoYoutube(rawUrl, audioOnly, workDir, false))
                    } catch (primeiraFalha: Exception) {
                        // YouTube recusou (ex.: HTTP 400): atualiza o motor e tenta
                        // uma vez com outros clientes do player.
                        runCatching { YoutubeDL.getInstance().updateYoutubeDL(applicationContext) }
                        executarPedido(pedidoYoutube(rawUrl, audioOnly, workDir, true))
                    }
                    val outputFile = workDir.listFiles()?.firstOrNull { it.isFile && it.length() > 0 }
                        ?: throw IllegalStateException("Nenhum arquivo foi gerado.")
                    saveToDownloads(outputFile, audioOnly)
                }

                progressBar.progress = 100
                statusText.text = "✓  Concluído! Salvo em:\n$savedPath"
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
                btnRetry.visibility = View.VISIBLE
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
                "Este vídeo não está disponível ou é privado."
            else -> "Não foi possível baixar. Toque em Tentar de novo."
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
            val request = DownloadManager.Request(Uri.parse(rawUrl)).apply {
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

    // ---------- Historico com tela/player de cada item ----------

    private fun mostrarHistorico() {
        if (!::historicoBox.isInitialized) return
        pararPlayers()
        historicoBox.removeAllViews()
        val itens = Historico.listar(this)
        btnVerTudo.visibility = if (itens.size > 5) View.VISIBLE else View.GONE
        btnVerTudo.text = if (historicoExpandido) "Ver menos" else "Ver tudo"
        if (itens.isEmpty()) {
            historicoBox.addView(TextView(this).apply {
                text = "Nada baixado ainda. Cole um link acima e toque em Baixar; o que baixar aparece aqui, com a tela do vídeo ou da música."
                textSize = 14f
                setTextColor(APAGADO)
                background = arredondado(CARTAO, 16, BORDA)
                setPadding(dp(14), dp(14), dp(14), dp(14))
            })
            return
        }
        val visiveis = if (historicoExpandido) itens else itens.take(5)
        visiveis.forEach { historicoBox.addView(cartaoHistorico(it)) }
    }

    private fun cartaoHistorico(item: ItemHistorico): LinearLayout {
        val ehVideo = item.mimeType.startsWith("video")
        val cartao = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = arredondado(CARTAO, 18, BORDA)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        // Tela do item: miniatura/capa com play; tocando ali mesmo no app.
        val tela = FrameLayout(this).apply {
            background = if (ehVideo) arredondado(Color.BLACK, 12)
                else gradiente(intArrayOf(ROXO, AZUL), 12)
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(if (ehVideo) 190 else 120)
            )
        }
        val capa = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val simbolo = TextView(this).apply {
            text = if (ehVideo) "▶" else "♪"
            textSize = if (ehVideo) 30f else 44f
            setTextColor(TEXTO)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val play = TextView(this).apply {
            text = "▶"
            textSize = 22f
            setTextColor(TEXTO)
            gravity = Gravity.CENTER
            background = arredondado(Color.parseColor("#B31B2A3D"), 28, BORDA)
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        }
        tela.addView(capa)
        tela.addView(simbolo)
        tela.addView(play)
        tela.setOnClickListener { tocarItem(item, tela, capa, simbolo, play) }
        cartao.addView(tela)
        carregarMiniatura(item, capa, simbolo)

        cartao.addView(TextView(this).apply {
            text = item.nomeArquivo
            textSize = 16f
            setTextColor(TEXTO)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(12), 0, dp(4))
        })
        val formato = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
        cartao.addView(TextView(this).apply {
            text = formato.format(Date(item.dataMillis)) + " · " + item.ondeSalvou
            textSize = 12f
            setTextColor(APAGADO)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(12))
        })

        // Abrir / Compartilhar / Apagar: mesma altura, alinhados, bonitos.
        val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun botaoItem(rotulo: String, acao: () -> Unit) = botao(
            rotulo, arredondado(CAMPO, 10, BORDA), 44, 12f
        ).apply {
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            setOnClickListener { acao() }
        }
        val abrir = botaoItem("▶ Abrir") { abrirItem(item) }
        val compartilhar = botaoItem("↗ Compartilhar") { compartilharItem(item) }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = dp(8); marginEnd = dp(8)
            }
        }
        val apagar = botaoItem("Apagar") {
            Historico.remover(this, item)
            mostrarHistorico()
        }
        linha.addView(abrir)
        linha.addView(compartilhar)
        linha.addView(apagar)
        cartao.addView(linha)
        return cartao
    }

    private fun carregarMiniatura(item: ItemHistorico, capa: ImageView, simbolo: TextView) {
        val uri = uriDoItem(item) ?: return
        val chave = uri.toString()
        miniaturas[chave]?.let {
            capa.setImageBitmap(it)
            simbolo.visibility = View.GONE
            return
        }
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(this@MainActivity, uri)
                        if (item.mimeType.startsWith("video")) {
                            retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        } else {
                            retriever.embeddedPicture?.let {
                                BitmapFactory.decodeByteArray(it, 0, it.size)
                            }
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrNull()
            }
            if (bitmap != null) {
                miniaturas[chave] = bitmap
                capa.setImageBitmap(bitmap)
                simbolo.visibility = View.GONE
            }
        }
    }

    private fun tocarItem(
        item: ItemHistorico,
        tela: FrameLayout,
        capa: ImageView,
        simbolo: TextView,
        play: TextView
    ) {
        val uri = uriDoItem(item)
        if (uri == null) {
            statusText.text = "Arquivo ainda não achado em Downloads. Se o download acabou de começar, espere terminar."
            return
        }
        if (item.mimeType.startsWith("video")) {
            if (videoTocando != null && tela.getChildAt(0) is VideoView) {
                val video = tela.getChildAt(0) as VideoView
                if (video.isPlaying) video.pause() else video.start()
                return
            }
            pararPlayers()
            tela.removeAllViews()
            val video = VideoView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                )
                setVideoURI(uri)
                setMediaController(MediaController(this@MainActivity).also { it.setAnchorView(this) })
                setOnPreparedListener { it.start() }
                setOnErrorListener { _, _, _ ->
                    statusText.text = "Não foi possível tocar este vídeo aqui. Use Abrir."
                    true
                }
            }
            videoTocando = video
            tela.addView(video)
            video.requestFocus()
        } else {
            val atual = audioPlayer
            if (atual != null && audioOverlay === play) {
                if (atual.isPlaying) {
                    atual.pause(); play.text = "▶"
                } else {
                    atual.start(); play.text = "⏸"
                }
                return
            }
            pararPlayers()
            try {
                audioPlayer = MediaPlayer().apply {
                    setDataSource(this@MainActivity, uri)
                    setOnPreparedListener { it.start() }
                    setOnCompletionListener { play.text = "▶" }
                    prepareAsync()
                }
                audioOverlay = play
                play.text = "⏸"
            } catch (e: Exception) {
                statusText.text = "Não foi possível tocar este áudio aqui. Use Abrir."
            }
        }
    }

    private fun pararPlayers() {
        videoTocando?.stopPlayback()
        videoTocando = null
        runCatching { audioPlayer?.release() }
        audioPlayer = null
        audioOverlay?.text = "▶"
        audioOverlay = null
    }

    private fun uriDoItem(item: ItemHistorico): Uri? {
        item.uri?.let { return Uri.parse(it) }
        // Download direto: achar o arquivo em Downloads pelo nome.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projecao = arrayOf(MediaStore.MediaColumns._ID)
            val selecao = MediaStore.MediaColumns.DISPLAY_NAME + " = ?"
            runCatching {
                contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, projecao, selecao,
                    arrayOf(item.nomeArquivo), null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        return ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, cursor.getLong(0)
                        )
                    }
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
