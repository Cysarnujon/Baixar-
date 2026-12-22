package com.cysarnujon.baixar

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaScannerConnection
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Size
import android.widget.SeekBar
import android.app.AlertDialog
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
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
    private var engineInitJob: Job? = null
    private var engineUpdateJob: Job? = null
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

    private var videoPlayer: MediaPlayer? = null
    private var caixaPlayerAtiva: FrameLayout? = null
    private var botaoPlayVideo: ImageView? = null
    private var barraVideo: SeekBar? = null
    private var tempoVideo: TextView? = null
    private var audioPlayer: MediaPlayer? = null
    private var audioOverlay: ImageView? = null
    private var videoPreparado = false
    private var emTelaCheia = false
    private var caixaPaiOriginal: ViewGroup? = null
    private var caixaIndiceOriginal = 0
    private var caixaParamsOriginal: ViewGroup.LayoutParams? = null
    private var iconeTelaCheia: ImageView? = null
    private lateinit var cartaoEstado: LinearLayout
    private lateinit var rolagem: ScrollView
    private val relogio = Handler(Looper.getMainLooper())
    private val esconderAviso = Runnable { if (::cartaoEstado.isInitialized) cartaoEstado.visibility = View.GONE }
    private val atualizarBarra = object : Runnable {
        override fun run() {
            val mp = videoPlayer ?: return
            runCatching {
                if (mp.duration > 0) {
                    barraVideo?.progress = mp.currentPosition
                    tempoVideo?.text = formatarTempo(mp.currentPosition) + " / " + formatarTempo(mp.duration)
                }
            }
            relogio.postDelayed(this, 500)
        }
    }
    private val miniaturas = mutableMapOf<String, Bitmap>()

    companion object {
        private val FUNDO = Color.BLACK
        private val CARTAO = Color.parseColor("#10151C")
        private val CAMPO = Color.parseColor("#171E27")
        private val BORDA = Color.parseColor("#26313F")
        private val TEXTO = Color.parseColor("#F2F6FC")
        private val APAGADO = Color.parseColor("#8B98A8")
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
        if (videoPlayer?.isPlaying == true) {
            videoPlayer?.pause(); botaoPlayVideo?.setImageResource(R.drawable.ic_play)
        }
        if (audioPlayer?.isPlaying == true) {
            audioPlayer?.pause()
            audioOverlay?.setImageResource(R.drawable.ic_play)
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

    // Icone de verdade (vetor) ao lado do texto do botao. Nada de emoji.
    private fun iconeNoBotao(botao: Button, recurso: Int, cor: Int = TEXTO, tamanho: Int = 20) {
        val icone = resources.getDrawable(recurso, theme).mutate()
        icone.setTint(cor)
        icone.setBounds(0, 0, dp(tamanho), dp(tamanho))
        botao.setCompoundDrawables(icone, null, null, null)
        botao.compoundDrawablePadding = dp(8)
    }

    private fun iconeSolto(recurso: Int, cor: Int, tamanho: Int, fundo: GradientDrawable? = null): ImageView =
        ImageView(this).apply {
            setImageResource(recurso)
            setColorFilter(cor)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            if (fundo != null) background = fundo
            layoutParams = LinearLayout.LayoutParams(dp(tamanho), dp(tamanho))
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
        rolagem = ScrollView(this).apply { setBackgroundColor(FUNDO) }
        val scroll = rolagem
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }

        // Cabecalho no estilo da foto: icone em gradiente, nome, selo PRO.
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_logo)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
        }
        val titulos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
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
            setTextColor(Color.parseColor("#C4B5FD"))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = arredondado(Color.parseColor("#0B1220"), 7, ROXO)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(10) }
        })
        titulos.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        titulos.addView(linhaNome)
        titulos.addView(TextView(this).apply {
            text = "YT-DLP Engine"
            textSize = 14f
            setTextColor(APAGADO)
        })
        cabecalho.addView(logo)
        cabecalho.addView(titulos)
        fun botaoTopo(recurso: Int, acao: () -> Unit) = ImageView(this).apply {
            setImageResource(recurso)
            setColorFilter(Color.parseColor("#C9D4E3"))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = arredondado(CARTAO, 12, BORDA)
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) }
            setOnClickListener { acao() }
        }
        cabecalho.addView(botaoTopo(R.drawable.ic_settings) { abrirConfiguracoes() })
        cabecalho.addView(botaoTopo(R.drawable.ic_download) {
            rolagem.post { rolagem.smoothScrollTo(0, historicoBox.top) }
        })
        root.addView(cabecalho)

        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(20))
        })

        // Cartao do link: campo + colar/limpar.
        val cartaoLink = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = arredondado(CARTAO, 18, Color.parseColor("#2E3D52"))
            elevation = dp(4).toFloat()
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
            setPadding(dp(46), dp(10), dp(46), dp(10))
            background = arredondado(CAMPO, 12, BORDA)
        }
        val caixaCampo = FrameLayout(this)
        caixaCampo.addView(urlInput)
        caixaCampo.addView(iconeSolto(R.drawable.ic_link, APAGADO, 22).apply {
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER_VERTICAL or Gravity.START)
                .apply { marginStart = dp(14) }
        })
        caixaCampo.addView(iconeSolto(R.drawable.ic_mic, APAGADO, 22).apply {
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER_VERTICAL or Gravity.END)
                .apply { marginEnd = dp(6) }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { ditarLink() }
        })
        cartaoLink.addView(caixaCampo)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        btnPaste = botao("Colar link", arredondado(Color.parseColor("#101B28"), 12, Color.parseColor("#2A4A66")), 50, 14f).apply {
            setTextColor(Color.parseColor("#A9D1F5"))
            iconeNoBotao(this, R.drawable.ic_paste, Color.parseColor("#A9D1F5"), 19)
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(6) }
            setOnClickListener { pasteFromClipboard() }
        }
        btnClear = botao("Limpar", arredondado(Color.parseColor("#1D1216"), 12, Color.parseColor("#5A2A33")), 50, 14f).apply {
            setTextColor(Color.parseColor("#F2A0A8"))
            iconeNoBotao(this, R.drawable.ic_trash, Color.parseColor("#F27D8A"), 19)
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginStart = dp(6) }
            setOnClickListener { urlInput.setText("") }
        }
        actionRow.addView(btnPaste)
        actionRow.addView(btnClear)
        cartaoLink.addView(actionRow)
        root.addView(cartaoLink)

        // Um botao so: abre a barra com as opcoes MP4/MP3 e recolhe.
        btnBaixar = botao("Baixar", gradiente(intArrayOf(AZUL, ROXO)), 60, 17f).apply {
            elevation = dp(5).toFloat()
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
        btnMp4 = botao("Baixar vídeo (MP4)   HD", arredondado(AZUL), 56, 15f).apply {
            iconeNoBotao(this, R.drawable.ic_video)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { topMargin = dp(10) }
            setOnClickListener { alternarOpcoes(false); startDownload(audioOnly = false) }
        }
        btnMp3 = botao("Baixar áudio (MP3)   320kbps", arredondado(VERDE), 56, 15f).apply {
            iconeNoBotao(this, R.drawable.ic_headphones)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { topMargin = dp(10) }
            setOnClickListener { alternarOpcoes(false); startDownload(audioOnly = true) }
        }
        opcoesBox.addView(btnMp4)
        opcoesBox.addView(btnMp3)
        root.addView(opcoesBox)

        // Estado em cartao, como na foto.
        cartaoEstado = LinearLayout(this).apply {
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

        btnUpdate = botao("Atualizar motor (yt-dlp)", arredondado(CARTAO, 14, BORDA), 54, 14f).apply {
            iconeNoBotao(this, R.drawable.ic_refresh, Color.parseColor("#C9D4E3"), 19)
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
            setTextColor(APAGADO)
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
        alternarOpcoes(false)
    }

    private fun alternarOpcoes(abrir: Boolean = !opcoesAbertas) {
        opcoesAbertas = abrir
        opcoesBox.visibility = if (abrir) View.VISIBLE else View.GONE
        val baixar = resources.getDrawable(R.drawable.ic_download, theme).mutate()
        baixar.setTint(TEXTO); baixar.setBounds(0, 0, dp(21), dp(21))
        val seta = resources.getDrawable(
            if (abrir) R.drawable.ic_expand_less else R.drawable.ic_expand_more, theme
        ).mutate()
        seta.setTint(TEXTO); seta.setBounds(0, 0, dp(21), dp(21))
        btnBaixar.setCompoundDrawables(baixar, null, seta, null)
        btnBaixar.compoundDrawablePadding = dp(8)
    }

    private fun ditarLink() {
        runCatching {
            startActivityForResult(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale o link")
                }, 77
            )
        }.onFailure { mostrarEstado("Ditado por voz não está disponível neste aparelho.") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 77 && resultCode == RESULT_OK) {
            val falado = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()?.trim().orEmpty()
            if (falado.isNotEmpty()) urlInput.setText(falado)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (emTelaCheia) alternarTelaCheia() else super.onBackPressed()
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
        engineInitJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                }
                engineReady = true
                setControlsEnabled(true)
                statusText.text = "Pronto! Cole o link e toque em Baixar."
                // Mantem o yt-dlp atualizado sozinho, mas so 1x por dia:
                // atualizar a cada abertura competia com o download e demorava.
                val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
                val ultima = prefs.getLong("motor_atualizado_em", 0L)
                if (System.currentTimeMillis() - ultima > 24 * 60 * 60 * 1000L) {
                    engineUpdateJob = scope.launch(Dispatchers.IO) {
                        runCatching { YoutubeDL.getInstance().updateYoutubeDL(applicationContext) }
                            .onSuccess {
                                prefs.edit()
                                    .putLong("motor_atualizado_em", System.currentTimeMillis())
                                    .apply()
                            }
                    }
                }
            } catch (e: Exception) {
                statusText.text = "Erro ao iniciar motor: ${e.message}"
            }
        }
    }

    private fun updateEngine() {
        if (!engineReady || isDownloading) return
        setControlsEnabled(false)
        mostrarEstado("Atualizando yt-dlp...")
        scope.launch {
            try {
                val status = withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                }
                getSharedPreferences("baixar", Context.MODE_PRIVATE).edit()
                    .putLong("motor_atualizado_em", System.currentTimeMillis()).apply()
                avisoBreve("Motor atualizado.")
            } catch (e: Exception) {
                statusText.text = "Não foi possível atualizar: ${e.message}"
            } finally {
                setControlsEnabled(true)
            }
        }
    }

    private fun setControlsEnabled(enabled: Boolean) {
        val ativo = enabled && !isDownloading
        btnBaixar.isEnabled = ativo
        btnMp4.isEnabled = ativo
        btnMp3.isEnabled = ativo
        btnUpdate.isEnabled = ativo && engineReady
        val alfa = if (ativo) 1f else 0.55f
        btnBaixar.alpha = alfa
        btnMp4.alpha = alfa
        btnMp3.alpha = alfa
        btnUpdate.alpha = if (ativo && engineReady) 1f else 0.55f
    }

    private fun pedidoYoutube(url: String, audioOnly: Boolean, workDir: File, outroCliente: Boolean) =
        YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--windows-filenames")
            addOption("-N", "8")
            addOption("--socket-timeout", "15")
            addOption("--retries", "3")
            addOption("--fragment-retries", "3")
            if (outroCliente) addOption("--extractor-args", "youtube:player_client=android,ios,web")
            addOption("-o", "${workDir.absolutePath}/%(title).80B.%(ext)s")
            if (audioOnly) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                addOption("-f", "bv*[ext=mp4][vcodec^=avc1]+ba[ext=m4a]/bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b")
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
        mostrarEstado(if (audioOnly) "Preparando áudio MP3..." else "Preparando vídeo MP4...")

        scope.launch {
            val workDir = File(cacheDir, "dl_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                // Nao baixa junto da atualizacao automatica (disputava o motor);
                // ela agora e so 1x/dia, entao esperar e raro.
                engineUpdateJob?.join()
                engineInitJob?.join()
                val savedPath = withContext(Dispatchers.IO) {
                    try {
                        executarPedido(pedidoYoutube(rawUrl, audioOnly, workDir, false))
                    } catch (primeiraFalha: Exception) {
                        // So repete (atualizando o motor) se o YouTube recusou;
                        // outro erro falha rapido, sem baixar tudo de novo.
                        val msg = primeiraFalha.message.orEmpty()
                        val recusa = msg.contains("Precondition check failed") ||
                            msg.contains("HTTP Error 400") || msg.contains("HTTP Error 403") ||
                            msg.contains("Sign in to confirm")
                        if (!recusa) throw primeiraFalha
                        runCatching { YoutubeDL.getInstance().updateYoutubeDL(applicationContext) }
                        executarPedido(pedidoYoutube(rawUrl, audioOnly, workDir, true))
                    }
                    val outputFile = workDir.listFiles()?.firstOrNull { it.isFile && it.length() > 0 }
                        ?: throw IllegalStateException("Nenhum arquivo foi gerado.")
                    saveToDownloads(outputFile, audioOnly)
                }

                progressBar.progress = 100
                avisoBreve("Concluído! Salvo em " + savedPath.substringBeforeLast('/'))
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
                mostrarEstado(mensagemErroCurta(e))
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
        btnVerTudo.visibility = if (itens.isNotEmpty()) View.VISIBLE else View.GONE
        btnVerTudo.text = if (historicoExpandido) "Ver menos" else "Ver tudo (" + itens.size + ")"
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

    private fun formatarTempo(ms: Int): String {
        val seg = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", seg / 60, seg % 60)
    }

    private fun avisoBreve(texto: String) {
        // Aviso breve: aparece e some sozinho, sem ficar fixo na tela.
        relogio.removeCallbacks(esconderAviso)
        cartaoEstado.visibility = View.VISIBLE
        statusText.text = texto
        val visto = resources.getDrawable(R.drawable.ic_check, theme).mutate()
        visto.setTint(VERDE); visto.setBounds(0, 0, dp(20), dp(20))
        statusText.setCompoundDrawables(visto, null, null, null)
        statusText.compoundDrawablePadding = dp(8)
        relogio.postDelayed(esconderAviso, 3500)
    }

    private fun mostrarEstado(texto: String) {
        relogio.removeCallbacks(esconderAviso)
        cartaoEstado.visibility = View.VISIBLE
        statusText.setCompoundDrawables(null, null, null, null)
        statusText.text = texto
    }

    private fun abrirConfiguracoes() {
        AlertDialog.Builder(this)
            .setTitle("Configurações")
            .setItems(arrayOf("Atualizar motor (yt-dlp)", "Versão 1.5")) { _, qual ->
                if (qual == 0) updateEngine()
            }
            .show()
    }

    private fun cartaoHistorico(item: ItemHistorico): LinearLayout {
        val ehVideo = item.mimeType.startsWith("video")
        val cartao = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = arredondado(CARTAO, 18, Color.parseColor("#2E3D52"))
            elevation = dp(4).toFloat()
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        // Player do item: abre aqui dentro do cartao ao tocar na miniatura.
        // TextureView (nao VideoView/SurfaceView): dentro do ScrollView a
        // superficie do VideoView ficava preta e o MediaController flutuante
        // se mexia ao rolar. Controles sao filhos desta caixa: fixos no video.
        val caixaPlayer = FrameLayout(this).apply {
            background = arredondado(Color.BLACK, 12)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(210)
            ).apply { bottomMargin = dp(12) }
        }
        cartao.addView(caixaPlayer)

        // Linha da foto nova: miniatura pequena + titulo.
        val linhaTopo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val miniatura = FrameLayout(this).apply {
            background = if (ehVideo) arredondado(Color.BLACK, 10)
                else gradiente(intArrayOf(ROXO, AZUL), 10)
            layoutParams = LinearLayout.LayoutParams(dp(78), dp(78))
        }
        val capa = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val simbolo = ImageView(this).apply {
            setImageResource(R.drawable.ic_music)
            setColorFilter(TEXTO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(20), dp(20), dp(20), dp(20))
            visibility = if (ehVideo) View.GONE else View.VISIBLE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val play = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            setColorFilter(TEXTO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(9), dp(9), dp(9), dp(9))
            background = arredondado(Color.parseColor("#B3000000"), 20)
            layoutParams = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER)
        }
        val duracao = TextView(this).apply {
            textSize = 10f
            setTextColor(TEXTO)
            background = arredondado(Color.parseColor("#B3000000"), 5)
            setPadding(dp(4), dp(1), dp(4), dp(1))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply { marginStart = dp(4); bottomMargin = dp(4) }
        }
        miniatura.addView(capa)
        miniatura.addView(simbolo)
        miniatura.addView(play)
        miniatura.addView(duracao)
        linhaTopo.addView(miniatura)
        linhaTopo.addView(TextView(this).apply {
            text = item.nomeArquivo
            textSize = 16f
            setTextColor(TEXTO)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        linhaTopo.setOnClickListener { tocarItem(item, caixaPlayer, play) }
        cartao.addView(linhaTopo)

        // Data/caminho + tamanho do arquivo, como na foto.
        val linhaMeta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(12))
        }
        val formato = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
        linhaMeta.addView(TextView(this).apply {
            text = formato.format(Date(item.dataMillis)) + " · " + item.ondeSalvou
            textSize = 12f
            setTextColor(APAGADO)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val tamanho = TextView(this).apply {
            textSize = 11f
            setTextColor(APAGADO)
            background = arredondado(CAMPO, 6, BORDA)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            visibility = View.GONE
        }
        linhaMeta.addView(tamanho)
        cartao.addView(linhaMeta)
        carregarMiniatura(item, capa, simbolo, duracao, tamanho)

        // Abrir / Compartilhar / Apagar: mesma altura, alinhados.
        val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun botaoItem(rotulo: String, fundo: GradientDrawable, corTexto: Int, acao: () -> Unit) =
            botao(rotulo, fundo, 46, 12f).apply {
                setSingleLine(true)
                setTextColor(corTexto)
                setPadding(dp(2), 0, dp(2), 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
                setOnClickListener { acao() }
            }
        val abrir = botaoItem("ABRIR", arredondado(CAMPO, 10, BORDA), TEXTO) { abrirItem(item) }
            .apply { iconeNoBotao(this, R.drawable.ic_play, TEXTO, 16) }
        val compartilhar = botaoItem("COMPARTILHAR", arredondado(CAMPO, 10, BORDA), TEXTO) {
            compartilharItem(item)
        }.apply {
            iconeNoBotao(this, R.drawable.ic_share, TEXTO, 16)
            textSize = 11f
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = dp(8); marginEnd = dp(8)
            }
        }
        val apagar = botaoItem(
            "APAGAR",
            arredondado(Color.parseColor("#2A1518"), 10, Color.parseColor("#5A2730")),
            Color.parseColor("#F0939B")
        ) {
            Historico.remover(this, item)
            mostrarHistorico()
        }.apply { iconeNoBotao(this, R.drawable.ic_trash, Color.parseColor("#F27D8A"), 16) }
        linha.addView(abrir)
        linha.addView(compartilhar)
        linha.addView(apagar)
        cartao.addView(linha)
        return cartao
    }

    private fun quadroNaoPreto(bitmap: Bitmap): Boolean {
        val passoX = (bitmap.width / 8).coerceAtLeast(1)
        val passoY = (bitmap.height / 8).coerceAtLeast(1)
        var soma = 0L
        var conta = 0
        var x = passoX / 2
        while (x < bitmap.width) {
            var y = passoY / 2
            while (y < bitmap.height) {
                val pixel = bitmap.getPixel(x, y)
                soma += Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)
                conta++
                y += passoY
            }
            x += passoX
        }
        return conta > 0 && soma / conta > 24
    }

    private fun carregarMiniatura(
        item: ItemHistorico,
        capa: ImageView,
        simbolo: ImageView,
        duracao: TextView,
        tamanho: TextView
    ) {
        val uri = uriDoItem(item) ?: return
        val chave = uri.toString()
        miniaturas[chave]?.let {
            capa.setImageBitmap(it)
            simbolo.visibility = View.GONE
        }
        scope.launch {
            val dados = withContext(Dispatchers.IO) {
                var bitmap: Bitmap? = miniaturas[chave]
                var duracaoMs = 0L
                var bytes = 0L
                runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                        ?.use { if (it.moveToFirst() && !it.isNull(0)) bytes = it.getLong(0) }
                }
                if (bitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    bitmap = runCatching {
                        contentResolver.loadThumbnail(uri, Size(320, 320), null)
                    }.getOrNull()?.takeIf { quadroNaoPreto(it) }
                }
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(this@MainActivity, uri)
                        duracaoMs = retriever
                            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                        if (bitmap == null) {
                            bitmap = if (item.mimeType.startsWith("video")) {
                                // Tenta varios pontos: o quadro de 1s pode ser preto.
                                val pontos = if (duracaoMs > 0) {
                                    listOf(0.1, 0.25, 0.5, 0.75)
                                        .map { (duracaoMs * 1000 * it).toLong() }
                                } else listOf(1_000_000L)
                                var achado: Bitmap? = null
                                var ultimo: Bitmap? = null
                                for (ponto in pontos) {
                                    val quadro = retriever.getFrameAtTime(
                                        ponto, MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                                    ) ?: continue
                                    ultimo = quadro
                                    if (quadroNaoPreto(quadro)) { achado = quadro; break }
                                }
                                achado ?: ultimo
                            } else {
                                retriever.embeddedPicture?.let {
                                    BitmapFactory.decodeByteArray(it, 0, it.size)
                                }
                            }
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                Triple(bitmap, duracaoMs, bytes)
            }
            val (bitmap, duracaoMs, bytes) = dados
            if (bitmap != null) {
                miniaturas[chave] = bitmap
                capa.setImageBitmap(bitmap)
                simbolo.visibility = View.GONE
            }
            if (duracaoMs > 0) {
                duracao.text = formatarTempo(duracaoMs.toInt())
                duracao.visibility = View.VISIBLE
            }
            if (bytes > 0) {
                tamanho.text = String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
                tamanho.visibility = View.VISIBLE
            }
        }
    }

    private fun tocarItem(item: ItemHistorico, caixaPlayer: FrameLayout, play: ImageView) {
        val uri = uriDoItem(item)
        if (uri == null) {
            mostrarEstado("Arquivo ainda não achado em Downloads. Se o download acabou de começar, espere terminar.")
            return
        }
        if (!item.mimeType.startsWith("video")) {
            val atual = audioPlayer
            if (atual != null && audioOverlay === play) {
                if (atual.isPlaying) {
                    atual.pause(); play.setImageResource(R.drawable.ic_play)
                } else {
                    atual.start(); play.setImageResource(R.drawable.ic_pause)
                }
                return
            }
            pararPlayers()
            try {
                audioPlayer = MediaPlayer().apply {
                    setDataSource(this@MainActivity, uri)
                    setOnPreparedListener { it.start() }
                    setOnCompletionListener { play.setImageResource(R.drawable.ic_play) }
                    prepareAsync()
                }
                audioOverlay = play
                play.setImageResource(R.drawable.ic_pause)
            } catch (e: Exception) {
                mostrarEstado("Não foi possível tocar este áudio aqui. Use Abrir.")
            }
            return
        }

        // Video: mesmo item tocando -> pausa/continua.
        if (videoPlayer != null && caixaPlayerAtiva === caixaPlayer) {
            val mp = videoPlayer!!
            if (mp.isPlaying) {
                mp.pause(); botaoPlayVideo?.setImageResource(R.drawable.ic_play)
            } else {
                mp.start(); botaoPlayVideo?.setImageResource(R.drawable.ic_pause)
            }
            return
        }
        pararPlayers()
        caixaPlayer.removeAllViews()
        caixaPlayer.visibility = View.VISIBLE
        caixaPlayerAtiva = caixaPlayer

        val textura = TextureView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        caixaPlayer.addView(textura)

        // Controles dentro da area do video: rolam junto, nao se mexem.
        val controles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = arredondado(Color.parseColor("#99000000"), 0)
            setPadding(dp(10), dp(4), dp(10), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        val linhaControles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun controle(recurso: Int, acao: () -> Unit) = ImageView(this).apply {
            setImageResource(recurso)
            setColorFilter(TEXTO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(11), dp(9), dp(11), dp(9))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(44))
            setOnClickListener { acao() }
        }
        val btnPlay = controle(R.drawable.ic_pause) {
            val mp = videoPlayer ?: return@controle
            if (mp.isPlaying) {
                mp.pause(); botaoPlayVideo?.setImageResource(R.drawable.ic_play)
            } else {
                mp.start(); botaoPlayVideo?.setImageResource(R.drawable.ic_pause)
            }
        }
        botaoPlayVideo = btnPlay
        tempoVideo = TextView(this).apply {
            text = "00:00 / 00:00"
            textSize = 12f
            setTextColor(TEXTO)
            setPadding(dp(8), 0, 0, 0)
        }
        linhaControles.addView(controle(R.drawable.ic_prev) {
            videoPlayer?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }
        })
        linhaControles.addView(btnPlay)
        linhaControles.addView(controle(R.drawable.ic_next) {
            videoPlayer?.let {
                it.seekTo((it.currentPosition + 10_000).coerceAtMost(it.duration))
            }
        })
        linhaControles.addView(tempoVideo)
        linhaControles.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        iconeTelaCheia = controle(R.drawable.ic_fullscreen) { alternarTelaCheia() }
        linhaControles.addView(iconeTelaCheia)
        controles.addView(linhaControles)
        barraVideo = SeekBar(this).apply {
            max = 0
            progressTintList = android.content.res.ColorStateList.valueOf(ROXO)
            thumbTintList = android.content.res.ColorStateList.valueOf(ROXO)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(barra: SeekBar, progresso: Int, doUsuario: Boolean) {
                    if (doUsuario) videoPlayer?.seekTo(progresso)
                }
                override fun onStartTrackingTouch(barra: SeekBar) {}
                override fun onStopTrackingTouch(barra: SeekBar) {}
            })
        }
        controles.addView(barraVideo)
        caixaPlayer.addView(controles)
        caixaPlayer.setOnClickListener {
            controles.visibility =
                if (controles.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        val mp = MediaPlayer()
        videoPlayer = mp
        videoPreparado = false
        textura.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(superficie: SurfaceTexture, largura: Int, altura: Int) {
                runCatching {
                    mp.setSurface(Surface(superficie))
                    if (videoPreparado) return@runCatching
                    mp.setDataSource(this@MainActivity, uri)
                    mp.setOnPreparedListener { pronto ->
                        videoPreparado = true
                        barraVideo?.max = pronto.duration
                        ajustarTextura(textura, pronto.videoWidth, pronto.videoHeight)
                        pronto.start()
                        relogio.removeCallbacks(atualizarBarra)
                        relogio.post(atualizarBarra)
                    }
                    mp.setOnCompletionListener { botaoPlayVideo?.setImageResource(R.drawable.ic_play) }
                    mp.setOnErrorListener { _, _, _ ->
                        mostrarEstado("Não foi possível tocar este vídeo aqui. Use Abrir.")
                        true
                    }
                    mp.prepareAsync()
                }.onFailure {
                    mostrarEstado("Não foi possível tocar este vídeo aqui. Use Abrir.")
                }
            }
            override fun onSurfaceTextureSizeChanged(superficie: SurfaceTexture, largura: Int, altura: Int) {
                videoPlayer?.let { ajustarTextura(textura, it.videoWidth, it.videoHeight) }
            }
            override fun onSurfaceTextureDestroyed(superficie: SurfaceTexture): Boolean = false
            override fun onSurfaceTextureUpdated(superficie: SurfaceTexture) {}
        }
    }

    private fun ajustarTextura(textura: TextureView, larguraVideo: Int, alturaVideo: Int) {
        // Encaixa o video inteiro dentro da caixa, sem esticar.
        if (larguraVideo <= 0 || alturaVideo <= 0) return
        val larguraCaixa = textura.width.toFloat()
        val alturaCaixa = textura.height.toFloat()
        if (larguraCaixa <= 0f || alturaCaixa <= 0f) return
        val escalaVideo = larguraVideo.toFloat() / alturaVideo
        val escalaCaixa = larguraCaixa / alturaCaixa
        val matriz = android.graphics.Matrix()
        if (escalaVideo > escalaCaixa) {
            val escalaY = escalaCaixa / escalaVideo
            matriz.setScale(1f, escalaY, larguraCaixa / 2f, alturaCaixa / 2f)
        } else {
            val escalaX = escalaVideo / escalaCaixa
            matriz.setScale(escalaX, 1f, larguraCaixa / 2f, alturaCaixa / 2f)
        }
        textura.setTransform(matriz)
    }

    private fun alternarTelaCheia() {
        val caixa = caixaPlayerAtiva ?: return
        if (!emTelaCheia) {
            caixaPaiOriginal = caixa.parent as? ViewGroup
            caixaIndiceOriginal = caixaPaiOriginal?.indexOfChild(caixa) ?: 0
            caixaParamsOriginal = caixa.layoutParams
            caixaPaiOriginal?.removeView(caixa)
            val decor = window.decorView as ViewGroup
            decor.addView(
                caixa,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            caixa.setBackgroundColor(Color.BLACK)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            iconeTelaCheia?.setImageResource(R.drawable.ic_fullscreen_exit)
            emTelaCheia = true
        } else {
            (caixa.parent as? ViewGroup)?.removeView(caixa)
            caixaPaiOriginal?.addView(caixa, caixaIndiceOriginal, caixaParamsOriginal)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            iconeTelaCheia?.setImageResource(R.drawable.ic_fullscreen)
            emTelaCheia = false
        }
        caixa.post {
            val textura = caixa.getChildAt(0) as? TextureView
            val mp = videoPlayer
            if (textura != null && mp != null) {
                runCatching { ajustarTextura(textura, mp.videoWidth, mp.videoHeight) }
            }
        }
    }

    private fun pararPlayers() {
        if (emTelaCheia) alternarTelaCheia()
        relogio.removeCallbacks(atualizarBarra)
        runCatching { videoPlayer?.release() }
        videoPlayer = null
        caixaPlayerAtiva?.visibility = View.GONE
        caixaPlayerAtiva?.removeAllViews()
        caixaPlayerAtiva = null
        botaoPlayVideo = null
        barraVideo = null
        tempoVideo = null
        runCatching { audioPlayer?.release() }
        audioPlayer = null
        audioOverlay?.setImageResource(R.drawable.ic_play)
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
