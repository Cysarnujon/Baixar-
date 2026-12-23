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
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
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
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import android.provider.DocumentsContract
import android.text.Editable
import android.text.TextWatcher
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject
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
    private lateinit var btnOpcoes: Button
    private lateinit var palco: FrameLayout
    private var folhaOpcoes: FrameLayout? = null
    private lateinit var opcoesBox: LinearLayout
    private lateinit var btnMp4: Button
    private lateinit var btnMp3: Button
    private lateinit var btnUpdate: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var btnRetry: Button
    private lateinit var previaBox: LinearLayout
    private lateinit var previaImagem: ImageView
    private lateinit var previaTitulo: TextView
    private lateinit var previaMeta: TextView
    private lateinit var previaQualidades: TextView
    private var previaJob: Job? = null
    private var previaUrlAtual = ""
    private var processoAtualId: String? = null
    private var ultimoProgresso = 0
    private lateinit var historicoBox: LinearLayout
    private lateinit var paginaBox: FrameLayout
    private lateinit var caixaBuscaHistorico: FrameLayout
    private var paginaAtual: String? = null
    private lateinit var btnVerTudo: TextView
    private var ultimoAudioOnly: Boolean? = null
    private var qualidadeIdx = 0
    private var baixarLegenda = false
    private var baixarPlaylist = false
    private var trechoInicio = ""
    private var trechoFim = ""
    private var nomePersonalizado = ""
    private var buscaHistorico = ""
    private val filaDownloads = ArrayDeque<Pair<String, Boolean>>()
    private lateinit var btnQualidade: Button
    private lateinit var btnLegenda: Button
    private lateinit var btnPlaylist: Button
    private lateinit var btnTrecho: Button
    private lateinit var btnNome: Button
    private lateinit var btnFila: Button
    private var ultimaUriSalva: String? = null
    // 2.5: tamanhos por qualidade vindos da previa (altura -> bytes),
    // link copiado ja oferecido e rede observada p/ o agendado no Wi-Fi.
    private var tamanhosQualidade: Map<Int, Long> = emptyMap()
    private var linkOferecido = ""
    private var redeCallback: ConnectivityManager.NetworkCallback? = null
    private var ultimaNotificacaoPct = -1
    // 2.7: etapas na ordem que o Fernando pediu na foto:
    // preparando, convertendo, baixando, pronto. Nas etapas sem
    // porcentagem do motor (preparando/convertendo) a porcentagem
    // anda pelo tempo decorrido (estimada, ate 99%) e, se a linha
    // do motor trouxer uma porcentagem de verdade, ela prevalece.
    private lateinit var carregamentoEtapa: ProgressBar
    private var rotulosEtapas: List<TextView> = emptyList()
    private var etapaAtual = -1
    private var etapaBaseTexto = ""
    private var etapaInicioMs = 0L
    private var etapaPct = 0
    private var etapaPctReal = 0
    private val relogioEtapa = Handler(Looper.getMainLooper())
    private val atualizarEtapaEstimada = object : Runnable {
        override fun run() {
            if (etapaAtual != 0 && etapaAtual != 1) return
            val decorrido = (System.currentTimeMillis() - etapaInicioMs)
                .coerceAtLeast(0L)
            // Curva suave: anda rapido no comeco e desacelera perto
            // do fim, sem nunca fingir 100% antes de terminar.
            val tau = if (etapaAtual == 0) 8000.0 else 6000.0
            val estimada = (99.0 * (1.0 - kotlin.math.exp(-decorrido / tau)))
                .toInt().coerceIn(0, 99)
            val pct = maxOf(estimada, etapaPctReal).coerceIn(0, 99)
            if (pct != etapaPct || decorrido < 300L) {
                etapaPct = pct
                if (::progressBar.isInitialized) {
                    progressBar.isIndeterminate = false
                    progressBar.setProgress(pct, true)
                }
                if (::statusText.isInitialized && etapaBaseTexto.isNotEmpty()) {
                    statusText.text = etapaBaseTexto + ": " + pct + "%"
                }
                if (pct != ultimaNotificacaoPct) {
                    ultimaNotificacaoPct = pct
                    ServicoDownload.progresso(
                        this@MainActivity,
                        etapaBaseTexto + ": " + pct + "%", pct
                    )
                }
            }
            relogioEtapa.postDelayed(this, 250)
        }
    }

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

    // Sistema de design: tokens unicos de cor vindos da paleta do tema
    // escolhido nas configuracoes (1.9), espacamento em grade de 4/8dp,
    // raios e elevacoes consistentes e uma so familia tipografica por vez
    // (a que o Fernando escolher), em pesos por nivel.
    private data class Paleta(
        val fundo: Int, val fundoTopo: Int, val cartao: Int, val cartaoAlto: Int,
        val campo: Int, val borda: Int, val bordaSuave: Int, val texto: Int,
        val suave: Int, val apagado: Int, val acento: Int, val acentoClaro: Int,
        val acentoFundo: Int, val claro: Boolean = false,
        val monocromatico: Boolean = false
    )

    private fun paletaDoTema(tema: String): Paleta = when (tema) {
        // Preto (2.3): so preto com detalhes brancos, nada de azul.
        "preto" -> Paleta(
            Color.parseColor("#000000"), Color.parseColor("#0A0A0A"),
            Color.parseColor("#121212"), Color.parseColor("#1C1C1C"),
            Color.parseColor("#0D0D0D"), Color.parseColor("#2C2C2C"),
            Color.parseColor("#232323"), Color.parseColor("#FFFFFF"),
            Color.parseColor("#D4D4D4"), Color.parseColor("#9A9A9A"),
            Color.parseColor("#FFFFFF"), Color.parseColor("#FFFFFF"),
            Color.parseColor("#262626"), monocromatico = true
        )
        // Branco (2.3): so branco e preto, nada de azul.
        "branco" -> Paleta(
            Color.parseColor("#FFFFFF"), Color.parseColor("#FFFFFF"),
            Color.parseColor("#FFFFFF"), Color.parseColor("#FFFFFF"),
            Color.parseColor("#F2F2F2"), Color.parseColor("#D9D9D9"),
            Color.parseColor("#E5E5E5"), Color.parseColor("#000000"),
            Color.parseColor("#333333"), Color.parseColor("#737373"),
            Color.parseColor("#000000"), Color.parseColor("#000000"),
            Color.parseColor("#EBEBEB"), claro = true, monocromatico = true
        )
        "roxo" -> Paleta(
            Color.parseColor("#0D0716"), Color.parseColor("#1B0F33"),
            Color.parseColor("#1A1230"), Color.parseColor("#251A42"),
            Color.parseColor("#130B24"), Color.parseColor("#3B2A63"),
            Color.parseColor("#2C1F4D"), Color.parseColor("#F5F0FF"),
            Color.parseColor("#DDD6FE"), Color.parseColor("#A78BCA"),
            Color.parseColor("#8B5CF6"), Color.parseColor("#C4B5FD"),
            Color.parseColor("#2A1B4D")
        )
        "verde" -> Paleta(
            Color.parseColor("#04120C"), Color.parseColor("#0A2418"),
            Color.parseColor("#0C2118"), Color.parseColor("#123324"),
            Color.parseColor("#081A12"), Color.parseColor("#1F4D36"),
            Color.parseColor("#173B2A"), Color.parseColor("#ECFDF5"),
            Color.parseColor("#A7F3D0"), Color.parseColor("#7FB69B"),
            Color.parseColor("#10B981"), Color.parseColor("#6EE7B7"),
            Color.parseColor("#123B2A")
        )
        "vermelho" -> Paleta(
            Color.parseColor("#140607"), Color.parseColor("#2A0D10"),
            Color.parseColor("#221014"), Color.parseColor("#30171C"),
            Color.parseColor("#1A0B0E"), Color.parseColor("#4D232B"),
            Color.parseColor("#3A1A20"), Color.parseColor("#FFF1F2"),
            Color.parseColor("#FECDD3"), Color.parseColor("#C08A94"),
            Color.parseColor("#F43F5E"), Color.parseColor("#FDA4AF"),
            Color.parseColor("#3D1620")
        )
        // Automatico: segue o claro/escuro do celular.
        "automatico" -> {
            val noite = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            paletaDoTema(if (noite) "marinho" else "branco")
        }
        // Azul marinho: o tema original do app.
        else -> Paleta(
            Color.parseColor("#05080F"), Color.parseColor("#0C1526"),
            Color.parseColor("#111A2B"), Color.parseColor("#18243A"),
            Color.parseColor("#0B1220"), Color.parseColor("#263650"),
            Color.parseColor("#1C2A42"), Color.parseColor("#F8FAFC"),
            Color.parseColor("#CBD5E1"), Color.parseColor("#8FA1B8"),
            Color.parseColor("#3B82F6"), Color.parseColor("#60A5FA"),
            Color.parseColor("#16283F")
        )
    }

    private var temaAtual = "marinho"
    private var familiaAtual = "manrope"
    private var paleta: Paleta = paletaDoTema("marinho")
    private val FUNDO get() = paleta.fundo
    private val FUNDO_TOPO get() = paleta.fundoTopo
    private val CARTAO get() = paleta.cartao
    private val CARTAO_ALTO get() = paleta.cartaoAlto
    private val CAMPO get() = paleta.campo
    private val BORDA get() = paleta.borda
    private val BORDA_SUAVE get() = paleta.bordaSuave
    private val TEXTO get() = paleta.texto
    private val SUAVE get() = paleta.suave
    private val APAGADO get() = paleta.apagado
    private val AZUL get() = paleta.acento
    private val AZUL_CLARO get() = paleta.acentoClaro
    private val ACENTO_FUNDO get() = paleta.acentoFundo
    // Nos temas branco/preto nao entra cor nenhuma: o visto, a capa de
    // audio e o apagar usam o proprio preto/branco do tema (2.3).
    private val VERDE get() =
        if (paleta.monocromatico) TEXTO else Color.parseColor("#10B981")
    private val ROXO get() =
        if (paleta.monocromatico) ACENTO_FUNDO else Color.parseColor("#8B5CF6")
    private val VERMELHO get() =
        if (paleta.monocromatico) TEXTO else Color.parseColor("#FB7185")

    private val temas = listOf(
        Triple("branco", "Branco", "Claro, fundo branco"),
        Triple("preto", "Preto", "Preto de verdade, economiza bateria"),
        Triple("marinho", "Azul marinho", "O tema original do app"),
        Triple("roxo", "Roxo", "Escuro com roxo"),
        Triple("verde", "Verde", "Escuro com verde"),
        Triple("vermelho", "Vermelho", "Escuro com vermelho"),
        Triple("automatico", "Automático", "Segue o claro/escuro do celular")
    )

    private val familias = listOf(
        "manrope" to "Manrope",
        "spacegrotesk" to "Space Grotesk",
        "sora" to "Sora",
        "bricolage" to "Bricolage Grotesque",
        "playfair" to "Playfair Display",
        "jetbrainsmono" to "JetBrains Mono",
        "baloo2" to "Baloo 2",
        "bebasneue" to "Bebas Neue"
    )

    private fun carregarAparencia() {
        // Nunca pode derrubar a abertura: preferencia invalida ou erro
        // qualquer volta para o padrao (marinho + Manrope).
        runCatching {
            val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
            val tema = prefs.getString("tema", "marinho") ?: "marinho"
            val fonte = prefs.getString("fonte", "manrope") ?: "manrope"
            temaAtual = if (temas.any { it.first == tema }) tema else "marinho"
            familiaAtual = if (familias.any { it.first == fonte }) fonte else "manrope"
            paleta = paletaDoTema(temaAtual)
        }.onFailure {
            temaAtual = "marinho"
            familiaAtual = "manrope"
            paleta = paletaDoTema("marinho")
        }
    }

    // Barra de status, navegacao e fundo da janela acompanham o tema.
    private fun aplicarTemaNaJanela() {
        runCatching { aplicarTemaNaJanelaInterno() }
    }

    private fun aplicarTemaNaJanelaInterno() {
        window.statusBarColor = FUNDO_TOPO
        window.navigationBarColor = FUNDO
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(FUNDO))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controlador = window.insetsController
            val mascara = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            controlador?.setSystemBarsAppearance(if (paleta.claro) mascara else 0, mascara)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (paleta.claro) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else 0
        }
    }

    // Trocar fonte/tema: guarda, remonta a tela inteira na hora e volta
    // para a pagina de onde ele escolheu, para ver o resultado ali mesmo.
    private fun reconstruir(depois: () -> Unit) {
        val linkGuardado = if (::urlInput.isInitialized) urlInput.text.toString() else ""
        buildUi()
        if (linkGuardado.isNotEmpty()) urlInput.setText(linkGuardado)
        mostrarHistorico()
        if (engineReady) {
            if (!isDownloading) cartaoEstado.visibility = View.GONE
            setControlsEnabled(true)
        }
        depois()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        carregarAparencia()
        buildUi()
        mostrarHistorico()
        handleShareIntent(intent)
        // Tutorial (2.6): na primeira vez que abre depois de instalar
        // mostra como usa; depois so pelo menu, se ele quiser rever.
        if (!getSharedPreferences("baixar", Context.MODE_PRIVATE)
                .getBoolean("tutorial_visto", false)
        ) {
            mostrarTutorial(0, primeiraVez = true)
        }
        pedirPermissaoNotificacao()
        initEngine()
        observarRede()
        verificarAgendados()
        verificarAtualizacaoApp(silencioso = true)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Link copiado (2.5): ao voltar para o app, se copiou um link
        // novo, oferece colar e baixar. Uma vez por link, sem insistir.
        if (!hasFocus || isDownloading || paginaAtual != null) return
        if (!::urlInput.isInitialized) return
        runCatching {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val texto = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            val url = MediaSourceRegistry.extractUrl(texto) ?: return@runCatching
            val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
            if (url == linkOferecido || url == prefs.getString("link_oferecido", "") ||
                urlInput.text.toString().contains(url)
            ) {
                return@runCatching
            }
            linkOferecido = url
            prefs.edit().putString("link_oferecido", url).apply()
            val fonte = MediaSourceRegistry.nomeFonte(url)
            AlertDialog.Builder(this)
                .setTitle("Link copiado")
                .setMessage(
                    (if (fonte != null) "Link do $fonte copiado. " else "Link copiado. ") +
                        "Quer colar aqui para baixar?"
                )
                .setPositiveButton("Colar") { _, _ ->
                    urlInput.setText(url)
                    alternarOpcoes(true)
                }
                .setNegativeButton("Agora não", null)
                .show().also { estilizarDialogo(it) }
        }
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
        redeCallback?.let { cb ->
            runCatching {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager)
                    .unregisterNetworkCallback(cb)
            }
        }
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

    private fun gradienteVertical(cores: IntArray, raio: Int = 16, borda: Int? = null): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, cores).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(raio).toFloat()
            if (borda != null) setStroke(dp(1), borda)
        }

    // Superficie em camadas: luz de cima, sombra embaixo, borda fina.
    private fun superficie(raio: Int = 20): GradientDrawable =
        gradienteVertical(intArrayOf(CARTAO_ALTO, CARTAO), raio, BORDA_SUAVE)

    // Estado de toque de verdade: ripple recortado no raio do componente.
    private fun tocavel(fundo: GradientDrawable, raio: Int = 16): RippleDrawable {
        val mascara = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = dp(raio).toFloat()
        }
        return RippleDrawable(
            ColorStateList.valueOf(
                Color.parseColor(if (paleta.claro) "#1F000000" else "#33FFFFFF")
            ), fundo, mascara
        )
    }

    // Uma so tipografia no app inteiro por vez: a familia que o Fernando
    // escolher nas configuracoes (8 opcoes livres embutidas no APK),
    // peso por hierarquia. Bebas Neue so tem um peso (e so maiuscula);
    // Space Grotesk vai ate 700.
    private val fontesCache = mutableMapOf<String, Typeface>()
    private fun recursoFonte(familia: String, peso: Int): Int = when (familia) {
        "spacegrotesk" -> when {
            peso >= 700 -> R.font.spacegrotesk_700
            peso >= 600 -> R.font.spacegrotesk_600
            peso >= 500 -> R.font.spacegrotesk_500
            else -> R.font.spacegrotesk_400
        }
        "sora" -> when {
            peso >= 800 -> R.font.sora_800
            peso >= 700 -> R.font.sora_700
            peso >= 600 -> R.font.sora_600
            peso >= 500 -> R.font.sora_500
            else -> R.font.sora_400
        }
        "bricolage" -> when {
            peso >= 800 -> R.font.bricolage_800
            peso >= 700 -> R.font.bricolage_700
            peso >= 600 -> R.font.bricolage_600
            peso >= 500 -> R.font.bricolage_500
            else -> R.font.bricolage_400
        }
        "playfair" -> when {
            peso >= 800 -> R.font.playfair_800
            peso >= 700 -> R.font.playfair_700
            peso >= 600 -> R.font.playfair_600
            peso >= 500 -> R.font.playfair_500
            else -> R.font.playfair_400
        }
        "jetbrainsmono" -> when {
            peso >= 800 -> R.font.jetbrainsmono_800
            peso >= 700 -> R.font.jetbrainsmono_700
            peso >= 600 -> R.font.jetbrainsmono_600
            peso >= 500 -> R.font.jetbrainsmono_500
            else -> R.font.jetbrainsmono_400
        }
        "baloo2" -> when {
            peso >= 800 -> R.font.baloo2_800
            peso >= 700 -> R.font.baloo2_700
            peso >= 600 -> R.font.baloo2_600
            peso >= 500 -> R.font.baloo2_500
            else -> R.font.baloo2_400
        }
        "bebasneue" -> R.font.bebasneue_400
        else -> when {
            peso >= 800 -> R.font.manrope_800
            peso >= 700 -> R.font.manrope_700
            peso >= 600 -> R.font.manrope_600
            peso >= 500 -> R.font.manrope_500
            else -> R.font.manrope_400
        }
    }

    private fun fonteDe(familia: String, peso: Int): Typeface =
        fontesCache.getOrPut(familia + "_" + peso) {
            // Se o recurso da fonte faltar ou estiver invalido no APK,
            // usa a fonte padrao em vez de fechar o app ao abrir.
            runCatching {
                androidx.core.content.res.ResourcesCompat.getFont(
                    this, recursoFonte(familia, peso)
                )
            }.getOrNull() ?: Typeface.DEFAULT
        }

    private fun fonte(peso: Int): Typeface = fonteDe(familiaAtual, peso)

    // Dialogo tambem entra na fonte e no tema escolhidos (titulo, texto,
    // botoes e fundo), nao fica com a cara fixa do tema do Android.
    private fun estilizarDialogo(dialogo: AlertDialog, manterCores: Boolean = false) {
        if (!manterCores) {
            dialogo.window?.setBackgroundDrawable(arredondado(CARTAO, 20, BORDA_SUAVE))
        }
        fun aplicar(view: View) {
            when (view) {
                is Button -> {
                    view.typeface = fonte(700)
                    if (!manterCores) view.setTextColor(AZUL_CLARO)
                }
                is EditText -> {
                    view.cursorDoTema()
                    view.typeface = fonte(400)
                    if (!manterCores) {
                        view.setTextColor(TEXTO)
                        view.setHintTextColor(APAGADO)
                    }
                }
                is TextView -> {
                    val titulo = view.id == android.R.id.title
                    view.typeface = fonte(if (titulo) 700 else 500)
                    if (!manterCores) {
                        view.setTextColor(
                            if (view.id == android.R.id.message) SUAVE else TEXTO
                        )
                    }
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) aplicar(view.getChildAt(i))
            }
        }
        dialogo.window?.decorView?.let { aplicar(it) }
    }

    // Cursor e selecao do campo acompanham o tema; sem isso o Android
    // usa o azul do sistema mesmo no branco/preto (2.3).
    private fun EditText.cursorDoTema() {
        highlightColor = ACENTO_FUNDO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cursor = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                setColor(TEXTO)
                setSize(dp(2), dp(20))
            }
            setTextCursorDrawable(cursor)
            setTextSelectHandle(cursor)
            setTextSelectHandleLeft(cursor)
            setTextSelectHandleRight(cursor)
        }
    }

    private fun TextView.estilo(tamanho: Float, cor: Int, peso: Int = 400, espacamento: Float = 0f) {
        textSize = tamanho
        setTextColor(cor)
        typeface = fonte(peso)
        letterSpacing = espacamento
        includeFontPadding = false
    }

    private fun animarEntrada(view: View, atrasoMs: Long = 0) {
        view.alpha = 0f
        view.translationY = dp(14).toFloat()
        view.animate().alpha(1f).translationY(0f)
            .setStartDelay(atrasoMs).setDuration(320)
            .setInterpolator(DecelerateInterpolator()).start()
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
        typeface = fonte(700)
        letterSpacing = 0.04f
        isAllCaps = true
        background = tocavel(fundo, 16)
        stateListAnimator = null
        setPadding(dp(12), 0, dp(12), 0)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(altura)
        )
    }

    private fun buildUi() {
        aplicarTemaNaJanela()
        folhaOpcoes = null
        rolagem = ScrollView(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(FUNDO_TOPO, FUNDO, FUNDO)
            )
            isVerticalScrollBarEnabled = false
            // Preenche a altura da tela para o conteudo poder ficar
            // centralizado bem no meio (pedido dele na 2.1).
            isFillViewport = true
        }
        val scroll = rolagem
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(28))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Minimalismo (2.0): so o nome Baixar e a engrenagem, sem logo
        // grande, sem selo PRO e sem texto explicando.
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        cabecalho.addView(TextView(this).apply {
            text = "Baixar"
            estilo(26f, TEXTO, 800, -0.01f)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        })
        fun botaoTopo(recurso: Int, acao: () -> Unit) = ImageView(this).apply {
            setImageResource(recurso)
            setColorFilter(SUAVE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = tocavel(arredondado(Color.TRANSPARENT, 999), 999)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            setOnClickListener { acao() }
        }
        cabecalho.addView(botaoTopo(R.drawable.ic_settings) { abrirConfiguracoes() })
        root.addView(cabecalho)

        // Espaco flexivel acima: empurra a barra do link e os botoes
        // para o meio da tela (o de baixo equilibra).
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 0.9f)
        })

        // Campo do link + colar/limpar direto no fundo, sem o bloco
        // mais claro atras (pedido dele na 1.9).
        val cartaoLink = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        urlInput = EditText(this).apply {
            cursorDoTema()
            hint = "Cole um link para baixar..."
            setHintTextColor(APAGADO)
            estilo(15f, TEXTO, 400)
            setLineSpacing(0f, 1.25f)
            setSingleLine(false)
            maxLines = 3
            minHeight = dp(56)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), dp(12), dp(16), dp(12))
            background = gradienteVertical(
                intArrayOf(CAMPO, CAMPO), 16, BORDA
            )
        }
        val caixaCampo = FrameLayout(this)
        caixaCampo.addView(urlInput)
        caixaCampo.addView(iconeSolto(R.drawable.ic_link, APAGADO, 22).apply {
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER_VERTICAL or Gravity.START)
                .apply { marginStart = dp(14) }
        })
        cartaoLink.addView(caixaCampo)
        urlInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {
                agendarPrevia(t?.toString().orEmpty())
            }
            override fun afterTextChanged(t: Editable?) {}
        })

        // Previa do link: miniatura, titulo e duracao antes de baixar.
        previaBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        previaImagem = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = arredondado(CARTAO, 12)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(63))
        }
        val previaTextos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        previaTitulo = TextView(this).apply {
            estilo(14.5f, TEXTO, 600)
            setLineSpacing(0f, 1.25f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        previaMeta = TextView(this).apply {
            estilo(12.5f, APAGADO, 400)
            setPadding(0, dp(4), 0, 0)
        }
        previaQualidades = TextView(this).apply {
            estilo(12f, SUAVE, 500)
            setPadding(0, dp(3), 0, 0)
            visibility = View.GONE
        }
        previaTextos.addView(previaTitulo)
        previaTextos.addView(previaMeta)
        previaTextos.addView(previaQualidades)
        previaBox.addView(previaImagem)
        previaBox.addView(previaTextos)
        cartaoLink.addView(previaBox)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        btnPaste = botao("Colar link", gradienteVertical(intArrayOf(CARTAO_ALTO, CARTAO), 14, BORDA), 44, 13f).apply {
            setTextColor(SUAVE)
            iconeNoBotao(this, R.drawable.ic_paste, SUAVE, 19)
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) }
            setOnClickListener { pasteFromClipboard() }
        }
        btnClear = botao("Limpar", gradienteVertical(intArrayOf(CARTAO_ALTO, CARTAO), 14, BORDA), 44, 13f).apply {
            setTextColor(SUAVE)
            iconeNoBotao(this, R.drawable.ic_trash, SUAVE, 19)
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) }
            setOnClickListener { urlInput.setText("") }
        }
        actionRow.addView(btnPaste)
        actionRow.addView(btnClear)
        cartaoLink.addView(actionRow)
        root.addView(cartaoLink)

        // BAIXAR e Opcoes sao botoes separados: o BAIXAR expande so
        // video MP4 e audio MP3; os seis ajustes ficam na folha do
        // botao Opcoes (pedido dele na 1.9).
        val linhaBaixar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        // BAIXAR padrao como os outros botoes, sem azul (2.1): todos
        // da mesma cor, acompanhando o tema escolhido.
        btnBaixar = botao("Baixar", superficie(16), 52, 15.5f).apply {
            setTextColor(TEXTO)
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
            setOnClickListener { alternarOpcoes() }
        }
        btnOpcoes = botao("Opções", superficie(16), 52, 14f).apply {
            setTextColor(TEXTO)
            iconeNoBotao(this, R.drawable.ic_opcoes, TEXTO, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(52)
            ).apply { marginStart = dp(10) }
            setOnClickListener { abrirFolhaOpcoes() }
        }
        linhaBaixar.addView(btnBaixar)
        linhaBaixar.addView(btnOpcoes)
        root.addView(linhaBaixar)

        opcoesBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        btnMp4 = botao("MP4", superficie(16), 48, 14f).apply {
            setTextColor(TEXTO)
            iconeNoBotao(this, R.drawable.ic_video, TEXTO)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
            ).apply { topMargin = dp(10) }
            setOnClickListener { alternarOpcoes(false); startDownload(audioOnly = false) }
        }
        btnMp3 = botao("MP3", superficie(16), 48, 14f).apply {
            setTextColor(TEXTO)
            iconeNoBotao(this, R.drawable.ic_headphones, TEXTO)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
            ).apply { topMargin = dp(10) }
            setOnClickListener { alternarOpcoes(false); startDownload(audioOnly = true) }
        }
        opcoesBox.addView(btnMp4)
        opcoesBox.addView(btnMp3)
        root.addView(opcoesBox)

        // Estado em cartao, como na foto.
        cartaoEstado = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(2), dp(4), dp(2), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        statusText = TextView(this).apply {
            text = "Inicializando motor de download..."
            estilo(14f, SUAVE, 500)
            setLineSpacing(0f, 1.3f)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        // Carregamento visual (2.6): rodinha girando ao lado do texto
        // enquanto prepara/converte, para ver que esta trabalhando.
        carregamentoEtapa = ProgressBar(this).apply {
            isIndeterminate = true
            visibility = View.GONE
            indeterminateTintList =
                android.content.res.ColorStateList.valueOf(AZUL)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                .apply { marginEnd = dp(10) }
        }
        val linhaStatus = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        linhaStatus.addView(carregamentoEtapa)
        linhaStatus.addView(statusText)
        // Etapas (2.7): preparando, convertendo, baixando, pronto,
        // na ordem que o Fernando pediu. Uma linha so em cada selo,
        // para "Convertendo" nao quebrar letra para baixo.
        val linhaEtapas = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        rotulosEtapas = listOf("Preparando", "Convertendo", "Baixando", "Pronto")
            .map { nome ->
                TextView(this).apply {
                    text = nome
                    estilo(10f, APAGADO, 600)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setSingleLine(true)
                    ellipsize = null
                    includeFontPadding = false
                    background = arredondado(CARTAO, 999)
                    setPadding(dp(1), dp(6), dp(1), dp(6))
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { marginStart = dp(2); marginEnd = dp(2) }
                }.also { linhaEtapas.addView(it) }
            }
        etapaAtual = -1
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(AZUL)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDA)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4)
            ).apply { topMargin = dp(10) }
        }
        cartaoEstado.addView(linhaStatus)
        cartaoEstado.addView(linhaEtapas)
        cartaoEstado.addView(progressBar)
        // Sem botao de pausar (pedido dele na 2.1): so o progresso
        // com velocidade e tempo restante.
        root.addView(cartaoEstado)

        btnRetry = botao(
            "Tentar de novo",
            superficie(16),
            54, 15f
        ).apply {
            setTextColor(TEXTO)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                visibility = View.GONE
                if (filaDownloads.isEmpty()) {
                    ultimoAudioOnly?.let { startDownload(it) }
                } else {
                    processarFila()
                }
            }
        }
        root.addView(btnRetry)
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1.1f)
        })

        btnUpdate = botao("Atualizar motor (yt-dlp)", superficie(16), 52, 13.5f).apply {
            iconeNoBotao(this, R.drawable.ic_refresh, SUAVE, 19)
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { topMargin = dp(12) }
            setOnClickListener { updateEngine() }
        }

        btnVerTudo = TextView(this).apply {
            text = "Ver tudo"
            estilo(13.5f, AZUL_CLARO, 500)
            background = tocavel(arredondado(Color.TRANSPARENT, 999), 999)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                historicoExpandido = !historicoExpandido
                mostrarHistorico()
            }
        }

        val campoBusca = EditText(this).apply {
            cursorDoTema()
            hint = "Buscar no histórico pelo nome..."
            setHintTextColor(APAGADO)
            estilo(14f, TEXTO, 400)
            setSingleLine(true)
            setPadding(dp(48), dp(8), dp(16), dp(8))
            background = gradienteVertical(
                intArrayOf(CAMPO, CAMPO), 999, BORDA_SUAVE
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
            ).apply { bottomMargin = dp(12) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {
                    buscaHistorico = t?.toString()?.trim().orEmpty()
                    mostrarHistorico()
                }
                override fun afterTextChanged(t: Editable?) {}
            })
        }
        caixaBuscaHistorico = FrameLayout(this)
        caixaBuscaHistorico.addView(campoBusca)
        caixaBuscaHistorico.addView(iconeSolto(R.drawable.ic_search, APAGADO, 22).apply {
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER_VERTICAL or Gravity.START)
                .apply { marginStart = dp(14) }
        })
        historicoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        scroll.addView(root)
        // Paginas em tela inteira (configuracoes/historico) por cima da inicial.
        paginaBox = FrameLayout(this).apply {
            visibility = View.GONE
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(FUNDO_TOPO, FUNDO, FUNDO)
            )
        }
        palco = FrameLayout(this)
        palco.addView(scroll)
        palco.addView(paginaBox)
        setContentView(palco)
        alternarOpcoes(false)
        animarEntrada(cabecalho, 0)
        animarEntrada(cartaoLink, 60)
        animarEntrada(linhaBaixar, 120)
    }

    private fun alternarOpcoes(abrir: Boolean = !opcoesAbertas) {
        val mudou = abrir != opcoesAbertas
        opcoesAbertas = abrir
        if (abrir) {
            opcoesBox.visibility = View.VISIBLE
            if (mudou) {
                opcoesBox.alpha = 0f
                opcoesBox.translationY = -dp(8).toFloat()
                opcoesBox.animate().alpha(1f).translationY(0f)
                    .setDuration(240).setInterpolator(DecelerateInterpolator()).start()
                val largura = (opcoesBox.parent as? View)?.width ?: 0
                if (largura > 0) {
                    opcoesBox.measure(
                        View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    )
                    val alturaFinal = opcoesBox.measuredHeight
                    opcoesBox.layoutParams.height = 0
                    ValueAnimator.ofInt(0, alturaFinal).apply {
                        duration = 260
                        interpolator = DecelerateInterpolator()
                        addUpdateListener {
                            opcoesBox.layoutParams.height = it.animatedValue as Int
                            opcoesBox.requestLayout()
                        }
                        start()
                    }
                    opcoesBox.postDelayed({
                        opcoesBox.layoutParams.height =
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        opcoesBox.requestLayout()
                    }, 280)
                }
            }
        } else {
            opcoesBox.visibility = View.GONE
            opcoesBox.layoutParams.height = LinearLayout.LayoutParams.WRAP_CONTENT
        }
        val baixar = resources.getDrawable(R.drawable.ic_download, theme).mutate()
        baixar.setTint(TEXTO); baixar.setBounds(0, 0, dp(21), dp(21))
        val seta = resources.getDrawable(
            if (abrir) R.drawable.ic_expand_less else R.drawable.ic_expand_more, theme
        ).mutate()
        seta.setTint(TEXTO); seta.setBounds(0, 0, dp(21), dp(21))
        btnBaixar.setCompoundDrawables(baixar, null, seta, null)
        btnBaixar.compoundDrawablePadding = dp(8)
    }

    // Folha de baixo com os seis ajustes, aberta pelo botao Opcoes.
    private fun abrirFolhaOpcoes() {
        if (folhaOpcoes != null) return
        val overlay = FrameLayout(this)
        val cortina = View(this).apply {
            setBackgroundColor(Color.parseColor("#99000000"))
            setOnClickListener { fecharFolhaOpcoes() }
        }
        overlay.addView(cortina, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val folha = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradienteVertical(intArrayOf(CARTAO_ALTO, CARTAO), 24, BORDA_SUAVE).apply {
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
            elevation = dp(12).toFloat()
            setPadding(dp(16), dp(10), dp(16), dp(24))
        }
        folha.addView(View(this).apply {
            background = arredondado(BORDA, 999)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        })
        folha.addView(TextView(this).apply {
            text = "Opções"
            estilo(19f, TEXTO, 800, -0.01f)
        })
        folha.addView(TextView(this).apply {
            text = "Valem para o próximo download."
            estilo(12.5f, APAGADO, 400)
            setPadding(0, dp(3), 0, dp(14))
        })
        fun botaoOpcao(rotulo: String, acao: () -> Unit): Button =
            botao(rotulo, gradienteVertical(intArrayOf(CARTAO_ALTO, CARTAO), 16, BORDA_SUAVE), 56, 12f).apply {
                isAllCaps = false
                typeface = fonte(600)
                letterSpacing = 0f
                setTextColor(SUAVE)
                maxLines = 2
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.15f)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                layoutParams = LinearLayout.LayoutParams(0, dp(56), 1f)
                setOnClickListener { acao() }
            }
        val linha1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnQualidade = botaoOpcao("Qualidade") { dialogoQualidade() }
        btnLegenda = botaoOpcao("Legenda") {
            baixarLegenda = !baixarLegenda
            atualizarRotulosOpcoes()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = dp(8); marginEnd = dp(8)
            }
        }
        btnPlaylist = botaoOpcao("Playlist") {
            baixarPlaylist = !baixarPlaylist
            atualizarRotulosOpcoes()
        }
        linha1.addView(btnQualidade)
        linha1.addView(btnLegenda)
        linha1.addView(btnPlaylist)
        folha.addView(linha1)
        val linha2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        btnTrecho = botaoOpcao("Trecho") { dialogoTrecho() }
        btnNome = botaoOpcao("Renomear") { dialogoNome() }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = dp(8); marginEnd = dp(8)
            }
        }
        btnFila = botaoOpcao("Fila") { adicionarFila() }
        linha2.addView(btnTrecho)
        linha2.addView(btnNome)
        linha2.addView(btnFila)
        folha.addView(linha2)
        overlay.addView(folha, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        folhaOpcoes = overlay
        palco.addView(overlay)
        atualizarRotulosOpcoes()
        cortina.alpha = 0f
        cortina.animate().alpha(1f).setDuration(200).start()
        folha.translationY = dp(340).toFloat()
        folha.animate().translationY(0f).setDuration(280)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun fecharFolhaOpcoes() {
        val overlay = folhaOpcoes ?: return
        folhaOpcoes = null
        val folha = overlay.getChildAt(1)
        overlay.getChildAt(0).animate().alpha(0f).setDuration(200).start()
        folha.animate().translationY(dp(340).toFloat()).setDuration(240)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { palco.removeView(overlay) }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 88 && resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri != null) {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                getSharedPreferences("baixar", Context.MODE_PRIVATE).edit()
                    .putString("pasta_uri", uri.toString()).apply()
                avisoBreve("Pasta de destino escolhida.")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            folhaOpcoes != null -> fecharFolhaOpcoes()
            emTelaCheia -> alternarTelaCheia()
            paginaAtual == "fonte" || paginaAtual == "temas" -> abrirPersonalizacao()
            paginaAtual == "historico" || paginaAtual == "personalizacao" ||
                paginaAtual == "funcoes" -> abrirConfiguracoes()
            paginaAtual == "tutorial" -> concluirTutorial()
            paginaAtual != null -> fecharPagina()
            else -> super.onBackPressed()
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        // Compartilhar de outro app cai aqui ja preenchido (um ou varios links).
        val texto = when {
            intent?.action == Intent.ACTION_SEND ->
                intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            intent?.action == Intent.ACTION_SEND_MULTIPLE ->
                intent.getStringArrayListExtra(Intent.EXTRA_TEXT)
                    ?.joinToString("\n")?.trim()
            intent?.action == Intent.ACTION_VIEW -> intent.dataString?.trim()
            else -> null
        }
        // Atalho da tela inicial (2.5): colar o link ou abrir o historico.
        when (intent?.getStringExtra("atalho")) {
            "colar" -> {
                pasteFromClipboard()
                alternarOpcoes(true)
                return
            }
            "historico" -> {
                abrirConfiguracoes()
                abrirHistorico()
                return
            }
        }
        if (!texto.isNullOrEmpty()) {
            val urls = Regex("https?://[^\\s<>\"']+").findAll(texto)
                .map { it.value.trimEnd('.', ',', ';', ')', ']', '}', '>') }.toList()
            urlInput.setText(if (urls.isNotEmpty()) urls.joinToString("\n") else texto)
            alternarOpcoes(true)
            mostrarEstado("Link recebido. Toque em MP4 ou MP3 para baixar.")
        }
    }

    // Previa rapida (2.1): a 2.0 buscava tudo pelo motor (yt-dlp
    // --dump-json, com formatos completos) e demorava um monte.
    // Agora a miniatura vem direto pelo ID do video e o titulo por
    // uma busca leve (oEmbed), em paralelo e com timeout curto.
    // A duracao, que so o motor sabe, entra depois em segundo plano
    // sem travar a previa. Se tudo falhar, estado discreto, nunca
    // fica travado em "buscando".
    private fun extrairIdYoutube(url: String): String? {
        val padroes = listOf(
            Regex("[?&]v=([A-Za-z0-9_-]{11})"),
            Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
            Regex("/(?:shorts|live|embed|v)/([A-Za-z0-9_-]{11})")
        )
        return padroes.firstNotNullOfOrNull { it.find(url)?.groupValues?.get(1) }
    }

    private fun baixarBitmap(url: String): Bitmap? = runCatching {
        val conexao = URL(url).openConnection() as HttpURLConnection
        conexao.connectTimeout = 6000
        conexao.readTimeout = 6000
        conexao.inputStream.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    // Titulo, canal e miniatura sem ligar o motor: oEmbed publico do
    // YouTube, resposta pequena e rapida.
    private fun buscarTituloLeve(url: String): Triple<String, String, String?>? =
        buscarOEmbed("https://www.youtube.com/oembed?url=", url)

    // Previa leve do Spotify: titulo e capa pelo oEmbed publico.
    private fun buscarPreviaSpotify(url: String): Triple<String, String, String?>? =
        buscarOEmbed("https://open.spotify.com/oembed?url=", url)

    private fun buscarOEmbed(base: String, url: String): Triple<String, String, String?>? =
        runCatching {
            val endereco = base +
                URLEncoder.encode(url, "UTF-8") + "&format=json"
            val conexao = URL(endereco).openConnection() as HttpURLConnection
            conexao.connectTimeout = 6000
            conexao.readTimeout = 6000
            if (conexao.responseCode != 200) return@runCatching null
            val json = JSONObject(
                conexao.inputStream.bufferedReader().use { it.readText() }
            )
            val titulo = json.optString("title").takeIf { it.isNotBlank() }
                ?: return@runCatching null
            Triple(
                titulo,
                json.optString("author_name"),
                json.optString("thumbnail_url").takeIf { it.isNotBlank() }
            )
        }.getOrNull()

    // Informacao completa pelo motor, so como reserva (video que o
    // oEmbed nao entrega) e para a duracao: com timeout de verdade,
    // sem playlist e sem ficar tentando para sempre.
    private suspend fun buscarInfoMotor(url: String) =
        withTimeoutOrNull(25000) {
            withTimeoutOrNull(10000) { engineInitJob?.join() }
            if (!engineReady) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        YoutubeDL.getInstance().getInfo(
                            YoutubeDLRequest(url).apply {
                                addOption("--no-playlist")
                                addOption("--socket-timeout", "10")
                                addOption("--retries", "1")
                                if (MediaSourceRegistry.isYouTubeUrl(url)) {
                                    addOption(
                                        "--extractor-args",
                                        "youtube:player_client=android,ios"
                                    )
                                }
                            }
                        )
                    }.getOrNull()
                }
            }
        }


    // Tamanho por qualidade (2.5): le os formatos que o motor ja
    // trouxe na previa e soma video + melhor audio de cada altura.
    // Reflexao de proposito: se a biblioteca mudar os campos, a
    // previa segue sem tamanho em vez de quebrar o app.
    private fun campoReflexo(obj: Any, nome: String): Any? = runCatching {
        val getter = "get" + nome.replaceFirstChar { it.uppercase() }
        obj.javaClass.methods.firstOrNull { it.name == getter && it.parameterCount == 0 }
            ?.invoke(obj)
    }.getOrNull()

    private fun calcularTamanhos(info: Any?) {
        tamanhosQualidade = emptyMap()
        if (info == null) return
        runCatching {
            val formatos = campoReflexo(info, "formats") as? List<*> ?: return
            data class Formato(
                val altura: Int, val bytes: Long,
                val temVideo: Boolean, val temAudio: Boolean, val mp4: Boolean
            )
            val lista = formatos.filterNotNull().mapNotNull { fmt ->
                val bytes = (campoReflexo(fmt, "filesize") as? Number)?.toLong()
                    ?: (campoReflexo(fmt, "filesizeApprox") as? Number)?.toLong()
                    ?: return@mapNotNull null
                if (bytes <= 0) return@mapNotNull null
                val vcodec = campoReflexo(fmt, "vcodec")?.toString()
                val acodec = campoReflexo(fmt, "acodec")?.toString()
                Formato(
                    altura = (campoReflexo(fmt, "height") as? Number)?.toInt() ?: 0,
                    bytes = bytes,
                    temVideo = !vcodec.isNullOrBlank() && vcodec != "none",
                    temAudio = !acodec.isNullOrBlank() && acodec != "none",
                    mp4 = campoReflexo(fmt, "ext")?.toString() == "mp4"
                )
            }
            val melhorAudio = lista.filter { !it.temVideo && it.temAudio }
                .maxOfOrNull { it.bytes } ?: 0L
            val resultado = mutableMapOf<Int, Long>()
            for (alvo in listOf(1080, 720, 480, 360)) {
                val candidatos = lista.filter { it.temVideo && it.altura in 1..alvo }
                val escolhido = candidatos.maxWithOrNull(
                    compareBy<Formato> { it.altura }
                        .thenBy { if (it.mp4) 1 else 0 }
                        .thenBy { it.bytes }
                ) ?: continue
                resultado[alvo] = escolhido.bytes +
                    if (escolhido.temAudio) 0L else melhorAudio
            }
            tamanhosQualidade = resultado
        }
        mostrarTamanhosPrevia()
    }

    private fun formatarBytes(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> String.format(Locale.US, "%.1f GB", bytes / 1e9)
        bytes >= 1_000_000 -> String.format(Locale.US, "%.0f MB", bytes / 1e6)
        else -> String.format(Locale.US, "%.0f KB", bytes / 1e3)
    }

    private fun mostrarTamanhosPrevia() {
        if (!::previaQualidades.isInitialized) return
        if (tamanhosQualidade.isEmpty()) {
            previaQualidades.visibility = View.GONE
            return
        }
        previaQualidades.text = listOf(1080, 720, 480, 360)
            .mapNotNull { altura ->
                tamanhosQualidade[altura]?.let { "${altura}p ≈ ${formatarBytes(it)}" }
            }.joinToString(" · ")
        previaQualidades.visibility = View.VISIBLE
    }

    private fun dialogoQualidade() {
        val nomes = listOf("Auto", "1080p", "720p", "480p", "360p")
        val alturas = listOf(0, 1080, 720, 480, 360)
        val itens = nomes.mapIndexed { i, nome ->
            val tamanho = tamanhosQualidade[alturas[i]]
            nome + when {
                i == qualidadeIdx -> "  (atual)"
                tamanho != null -> "  ≈ " + formatarBytes(tamanho)
                else -> ""
            } + if (i == qualidadeIdx && tamanho != null) {
                "  ≈ " + formatarBytes(tamanho)
            } else ""
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Qualidade do vídeo")
            .setItems(itens) { _, qual ->
                qualidadeIdx = qual
                atualizarRotulosOpcoes()
            }
            .setNegativeButton("Cancelar", null)
            .show().also { estilizarDialogo(it) }
    }

    private fun agendarPrevia(texto: String) {
        val url = Regex("https?://[^\\s<>\"']+").find(texto)?.value
            ?.trimEnd('.', ',', ';', ')', ']', '}', '>')
        if (url.isNullOrEmpty()) {
            previaJob?.cancel()
            previaUrlAtual = ""
            tamanhosQualidade = emptyMap()
            if (::previaBox.isInitialized) previaBox.visibility = View.GONE
            return
        }
        if (url == previaUrlAtual) return
        previaUrlAtual = url
        previaJob?.cancel()
        previaJob = scope.launch {
            kotlinx.coroutines.delay(350)
            if (url != previaUrlAtual || isDownloading) return@launch
            previaImagem.setImageDrawable(null)
            previaTitulo.text = "Buscando informações do link..."
            previaMeta.text = ""
            previaQualidades.visibility = View.GONE
            tamanhosQualidade = emptyMap()
            previaBox.visibility = View.VISIBLE
            try {
                when {
                    MediaSourceRegistry.isYouTubeUrl(url) -> previaYoutube(url)
                    MediaSourceRegistry.isSpotifyUrl(url) -> {
                        val leve = withContext(Dispatchers.IO) { buscarPreviaSpotify(url) }
                        if (url != previaUrlAtual) return@launch
                        if (leve == null) {
                            previaTitulo.text = "Link do Spotify."
                            previaMeta.text = "Baixa o áudio em MP3."
                        } else {
                            previaTitulo.text = leve.first
                            previaMeta.text = "Spotify · baixa o áudio em MP3"
                            if (leve.third != null) {
                                val bmp = withContext(Dispatchers.IO) {
                                    baixarBitmap(leve.third!!)
                                }
                                if (bmp != null && url == previaUrlAtual) {
                                    previaImagem.setImageBitmap(bmp)
                                }
                            }
                        }
                    }
                    else -> {
                        val direto = MediaSourceRegistry.resolveDirectMedia(url)
                        if (direto != null) {
                            previaTitulo.text = direto.fileName
                            previaMeta.text = when (direto.kind) {
                                MediaKind.VIDEO -> "Arquivo de vídeo direto"
                                MediaKind.AUDIO -> "Arquivo de áudio direto"
                                MediaKind.IMAGE -> "Foto (arquivo direto)"
                                MediaKind.FILE -> "Arquivo direto"
                            }
                            return@launch
                        }
                        // Outro site: previa pelo motor quando der, com
                        // timeout; se pedir login ou bloquear, avisa de
                        // leve e libera, sem travar buscando.
                        val fonte = MediaSourceRegistry.nomeFonte(url)
                        val info = if (engineUpdateJob?.isActive == true) null
                            else buscarInfoMotor(url)
                        if (url != previaUrlAtual) return@launch
                        if (info == null) {
                            previaTitulo.text =
                                if (fonte != null) "Link do $fonte."
                                else "Link recebido."
                            previaMeta.text = "Pode baixar mesmo assim."
                            return@launch
                        }
                        calcularTamanhos(info)
                        previaTitulo.text =
                            info.title?.takeIf { it.isNotBlank() }
                                ?: if (fonte != null) "Link do $fonte" else "Link recebido"
                        val dur = info.duration.toLong()
                        previaMeta.text = listOfNotNull(
                            fonte,
                            if (dur > 0) formatarDuracao(dur) else null
                        ).joinToString(" · ")
                        if (!info.thumbnail.isNullOrBlank()) {
                            val bmp = withContext(Dispatchers.IO) {
                                baixarBitmap(info.thumbnail!!)
                            }
                            if (bmp != null && url == previaUrlAtual) {
                                previaImagem.setImageBitmap(bmp)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (url == previaUrlAtual) {
                    previaTitulo.text = "Não consegui carregar a prévia."
                    previaMeta.text = "Pode baixar mesmo assim."
                }
            }
        }
    }

    private suspend fun previaYoutube(url: String) {
        val id = extrairIdYoutube(url)
        // Miniatura direto pelo ID e titulo leve ao mesmo tempo.
        val miniatura = scope.async(Dispatchers.IO) {
            id?.let { baixarBitmap("https://i.ytimg.com/vi/$it/mqdefault.jpg") }
        }
        val leve = scope.async(Dispatchers.IO) { buscarTituloLeve(url) }
        val bmp = miniatura.await()
        if (url != previaUrlAtual) return
        if (bmp != null) previaImagem.setImageBitmap(bmp)
        val tituloLeve = leve.await()
        if (url != previaUrlAtual) return
        var canal = ""
        if (tituloLeve != null) {
            previaTitulo.text = tituloLeve.first
            canal = tituloLeve.second
            previaMeta.text = canal
            if (bmp == null && tituloLeve.third != null) {
                val outra = withContext(Dispatchers.IO) {
                    baixarBitmap(tituloLeve.third!!)
                }
                if (outra != null && url == previaUrlAtual) {
                    previaImagem.setImageBitmap(outra)
                }
            }
        } else {
            // Reserva pelo motor, com timeout: se nem assim vier,
            // avisa de leve e libera, sem travar buscando.
            val info = buscarInfoMotor(url)
            if (url != previaUrlAtual) return
            if (info == null) {
                previaTitulo.text = "Não consegui carregar a prévia."
                previaMeta.text = "Pode baixar mesmo assim."
                return
            }
            calcularTamanhos(info)
            previaTitulo.text =
                info.title?.takeIf { it.isNotBlank() } ?: "Vídeo do YouTube"
            val dur = info.duration.toLong()
            previaMeta.text = if (dur > 0) formatarDuracao(dur) else ""
            if (bmp == null && !info.thumbnail.isNullOrBlank()) {
                val outra = withContext(Dispatchers.IO) {
                    baixarBitmap(info.thumbnail!!)
                }
                if (outra != null && url == previaUrlAtual) {
                    previaImagem.setImageBitmap(outra)
                }
            }
            return
        }
        // Duracao em segundo plano: a previa ja esta na tela.
        // Nao compete com download nem com a atualizacao do motor.
        if (!isDownloading && engineUpdateJob?.isActive != true) {
            val info = buscarInfoMotor(url)
            if (url == previaUrlAtual && info != null) {
                calcularTamanhos(info)
                val dur = info.duration.toLong()
                if (dur > 0) {
                    previaMeta.text = formatarDuracao(dur) +
                        if (canal.isNotBlank()) " · $canal" else ""
                }
            }
        }
    }

    private fun formatarDuracao(segundos: Long): String {
        val h = segundos / 3600
        val m = (segundos % 3600) / 60
        val seg = segundos % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, seg)
        else String.format(Locale.US, "%d:%02d", m, seg)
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
                if (!isDownloading) cartaoEstado.visibility = View.GONE
                // Mantem o yt-dlp atualizado sozinho, mas so 1x por dia:
                // atualizar a cada abertura competia com o download e demorava.
                val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
                val ultima = prefs.getLong("motor_atualizado_em", 0L)
                if (System.currentTimeMillis() - ultima > 24 * 60 * 60 * 1000L) {
                    engineUpdateJob = scope.launch {
                        // Espera um pouco: atualizar o motor disputando
                        // rede/CPU com a previa e o primeiro download
                        // deixava tudo lento ao abrir.
                        kotlinx.coroutines.delay(45000)
                        runCatching {
                            withContext(Dispatchers.IO) {
                                YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                            }
                        }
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
        // Durante um download os botoes seguem ativos: tocar de novo
        // poe mais links na fila (varios de uma vez, 2.5).
        val ativo = enabled
        btnBaixar.isEnabled = ativo
        if (::btnOpcoes.isInitialized) {
            btnOpcoes.isEnabled = ativo
            btnOpcoes.alpha = if (ativo) 1f else 0.55f
        }
        btnMp4.isEnabled = ativo
        btnMp3.isEnabled = ativo
        btnUpdate.isEnabled = ativo && engineReady && !isDownloading
        val alfa = if (ativo) 1f else 0.55f
        btnBaixar.alpha = alfa
        btnMp4.alpha = alfa
        btnMp3.alpha = alfa
        btnUpdate.alpha = if (ativo && engineReady && !isDownloading) 1f else 0.55f
    }

    // Pedido do motor para qualquer site (2.4): YouTube, Instagram,
    // TikTok etc. e tambem a busca no YouTube das musicas do Spotify.
    // nomeSaida fixa o nome do arquivo (Spotify: "Artista - Musica").
    private fun pedidoMotor(
        url: String, audioOnly: Boolean, workDir: File, outroCliente: Boolean,
        nomeSaida: String? = null
    ) =
        YoutubeDLRequest(url).apply {
            // Playlist inteira so quando ele liga a opcao; senao, um video so.
            if (baixarPlaylist) addOption("--yes-playlist") else addOption("--no-playlist")
            addOption("--windows-filenames")
            // Continuar de onde parou se a internet cair (arquivo .part fica).
            addOption("--continue")
            addOption("--part")
            // Mais fragmentos em paralelo = baixa e prepara mais rapido.
            addOption("-N", "16")
            addOption("--socket-timeout", "15")
            addOption("--buffer-size", "64K")
            addOption("--retries", "5")
            addOption("--fragment-retries", "5")
            if (outroCliente) addOption("--extractor-args", "youtube:player_client=android,ios,web")
            val nome = nomePersonalizado.trim()
            val modelo = when {
                nomeSaida != null ->
                    nomeSaida.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(90) + ".%(ext)s"
                baixarPlaylist -> "%(playlist_index)02d - %(title).70B.%(ext)s"
                nome.isNotEmpty() -> nome.replace(Regex("[/\\\\:*?\"<>|]"), "_") + ".%(ext)s"
                else -> "%(title).80B.%(ext)s"
            }
            addOption("-o", "${workDir.absolutePath}/$modelo")
            if (trechoInicio.isNotEmpty() || trechoFim.isNotEmpty()) {
                val ini = trechoInicio.ifEmpty { "0" }
                val fim = trechoFim.ifEmpty { "inf" }
                addOption("--download-sections", "*$ini-$fim")
            }
            if (baixarLegenda) {
                addOption("--write-subs")
                addOption("--write-auto-subs")
                addOption("--sub-langs", "pt.*,en.*")
                addOption("--convert-subs", "srt")
            }
            val alturas = listOf(0, 1080, 720, 480, 360)
            val altura = alturas[qualidadeIdx]
            if (audioOnly) {
                // Pular a conversao quando der (2.6): se o site ja
                // entrega MP3, baixa esse direto, sem converter.
                addOption("-f", "ba[ext=mp3]/ba/b")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
                // Musica x audio de video (2.8): o motor entrega o
                // info e a capa ao lado; quem embute e o app, depois
                // de reconhecer se e musica (metadados + capa
                // quadrada) ou so audio de video (so a capa).
                addOption("--write-info-json")
                addOption("--write-thumbnail")
                addOption("--convert-thumbnails", "jpg")
            } else {
                // Formato direto MP4 (avc1) + M4A: juntar e copia, sem
                // converter o video de novo (era a demora de processar).
                val limite = if (altura > 0) "[height<=$altura]" else ""
                // Pular a conversao quando der (2.6): primeiro o
                // arquivo unico MP4 ja com som (nao junta nada);
                // depois video MP4 + audio M4A, que junta por copia.
                addOption(
                    "-f",
                    "b[ext=mp4][vcodec^=avc1][acodec!=none]$limite/" +
                        "bv*[ext=mp4][vcodec^=avc1]$limite+ba[ext=m4a]/" +
                        "bv*[ext=mp4]$limite+ba[ext=m4a]/b[ext=mp4]$limite/bv*$limite+ba/b"
                )
                addOption("--merge-output-format", "mp4")
            }
        }

    private fun executarPedido(request: YoutubeDLRequest) {
        val id = "dl_" + System.nanoTime()
        processoAtualId = id
        try {
            YoutubeDL.getInstance().execute(request, id) { progress, etaInSeconds, linha ->
                runOnUiThread {
                    if (progress >= 0f) {
                        mostrarEtapa(2)
                        ultimoProgresso = progress.toInt().coerceIn(0, 100)
                        progressBar.isIndeterminate = false
                        progressBar.setProgress(ultimoProgresso, true)
                        if (ultimoProgresso != ultimaNotificacaoPct) {
                            ultimaNotificacaoPct = ultimoProgresso
                            ServicoDownload.progresso(
                                this, "Baixando: $ultimoProgresso%", ultimoProgresso
                            )
                        }
                        val velocidade = linha?.let {
                            Regex("at\\s+([\\d.]+\\s*[KMG]iB/s)").find(it)?.groupValues?.get(1)
                        }
                        statusText.text = buildString {
                            append("Baixando: $ultimoProgresso%")
                            if (velocidade != null) append(" · $velocidade")
                            if (etaInSeconds > 0) {
                                append(" · faltam " + formatarRestante(etaInSeconds))
                            }
                        }
                    } else {
                        // Convertendo (2.7): rodinha girando e
                        // porcentagem andando, igual ao baixando. Se a
                        // linha do motor trouxer %, ela e aproveitada.
                        val pctLinha = linha?.let {
                            Regex("(\\d{1,3})\\s*%").find(it)
                                ?.groupValues?.get(1)?.toIntOrNull()
                        }
                        if (pctLinha != null && pctLinha in 0..99) {
                            etapaPctReal = maxOf(etapaPctReal, pctLinha)
                        }
                        mostrarEtapa(1, "Convertendo")
                    }
                }
            }
        } finally {
            if (processoAtualId == id) processoAtualId = null
        }
    }

    private fun startDownload(audioOnly: Boolean) {
        // Um link ou varios (um por linha): todos entram na fila.
        val texto = urlInput.text.toString()
        val urls = Regex("https?://[^\\s<>\"']+").findAll(texto)
            .map { it.value.trimEnd('.', ',', ';', ')', ']', '}', '>') }
            .distinct().toList()
        val lista = urls.ifEmpty {
            listOf(MediaSourceRegistry.extractUrl(texto) ?: texto.trim())
                .filter { it.isNotEmpty() }
        }
        if (lista.isEmpty()) {
            mostrarEstado("Cole um link primeiro.")
            return
        }
        // Agendar para o Wi-Fi (2.5): sem Wi-Fi, guarda e baixa
        // sozinho quando o Wi-Fi voltar.
        val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
        if (prefs.getBoolean("agendar_wifi", false) && !estaNoWifi()) {
            agendarLinks(lista, audioOnly)
            avisoBreve("Agendado: baixa sozinho quando o Wi-Fi voltar.")
            return
        }
        if (!podeBaixarNaRede()) return
        lista.forEach { filaDownloads.addLast(it to audioOnly) }
        atualizarRotulosOpcoes()
        if (lista.size > 1) mostrarEstado(lista.size.toString() + " links na fila.")
        processarFila()
    }

    private fun adicionarFila() {
        val texto = urlInput.text.toString()
        val urls = Regex("https?://[^\\s<>\"']+").findAll(texto)
            .map { it.value.trimEnd('.', ',', ';', ')', ']', '}', '>') }
            .distinct().toList()
        if (urls.isEmpty()) {
            mostrarEstado("Cole um link primeiro para pôr na fila.")
            return
        }
        // Na fila entra como video; ao baixar, vale o botao que ele tocar
        // se a fila estiver parada, ou o tipo do download em andamento.
        urls.forEach { filaDownloads.addLast(it to (ultimoAudioOnly ?: false)) }
        urlInput.setText("")
        atualizarRotulosOpcoes()
        mostrarEstado("Na fila: " + filaDownloads.size + ". Toque em MP4 ou MP3 para começar.")
    }

    private fun processarFila() {
        if (isDownloading) return
        val proximo = filaDownloads.removeFirstOrNull() ?: return
        atualizarRotulosOpcoes()
        baixarUm(proximo.first, proximo.second) { processarFila() }
    }

    // Um item para o motor baixar: entrada (link ou busca) e nome
    // fixo do arquivo, quando tiver (Spotify).
    private data class ItemMotor(val entrada: String, val nomeSaida: String? = null)

    private fun baixarUm(rawUrl: String, audioOnly: Boolean, aoTerminar: () -> Unit) {
        // Arquivo direto (video, audio, foto, PDF, APK): caminho proprio.
        val directMedia = MediaSourceRegistry.resolveDirectMedia(rawUrl)
        // So o audio de qualquer video (2.5): video direto tocando em
        // MP3 vai pelo motor, que extrai o audio.
        val soAudioDeVideoDireto = directMedia?.kind == MediaKind.VIDEO && audioOnly
        if (directMedia != null && !MediaSourceRegistry.isYouTubeUrl(rawUrl) &&
            !soAudioDeVideoDireto
        ) {
            if (directMedia.kind == MediaKind.AUDIO && !audioOnly) {
                mostrarEstado("O link informado é um áudio. Escolha MP3 para baixá-lo.", erro = true)
                aoTerminar()
                return
            }
            startDirectDownload(rawUrl, directMedia)
            aoTerminar()
            return
        }
        if (!rawUrl.startsWith("http://", true) && !rawUrl.startsWith("https://", true)) {
            mostrarEstado("Cole um link válido para baixar.")
            aoTerminar()
            return
        }
        // Spotify: le nome/artista e baixa o audio do YouTube em MP3.
        // Outros sites: o motor reconhece o link (Instagram, TikTok,
        // Facebook, X, SoundCloud, Vimeo, Twitch, podcast, Reddit,
        // Pinterest, Dailymotion, Bandcamp, Kwai, Threads...).
        val spotify = MediaSourceRegistry.isSpotifyUrl(rawUrl)
        val audioEfetivo = audioOnly || MediaSourceRegistry.fonteSoAudio(rawUrl)
        baixarComMotor(rawUrl, audioEfetivo, aoTerminar) {
            if (spotify) itensDoSpotify(rawUrl)
            else listOf(ItemMotor(rawUrl))
        }
    }

    // Le o link do Spotify (musica, album, playlist, episodio) pela
    // pagina publica do embed: titulo e artista de cada faixa.
    // Devolve a busca no YouTube de cada uma, com nome "Artista - Musica".
    private fun itensDoSpotify(url: String): List<ItemMotor> {
        val caminho = runCatching { Uri.parse(url).path.orEmpty() }.getOrDefault("")
        val partes = caminho.split('/').filter { it.isNotBlank() }
        val idxTipo = partes.indexOfFirst {
            it in listOf("track", "album", "playlist", "episode", "show")
        }
        if (idxTipo < 0 || idxTipo + 1 >= partes.size) {
            throw IllegalStateException("spotify-link")
        }
        val tipo = partes[idxTipo]
        val id = partes[idxTipo + 1]
        val conexao = URL("https://open.spotify.com/embed/$tipo/$id")
            .openConnection() as HttpURLConnection
        conexao.connectTimeout = 10000
        conexao.readTimeout = 15000
        conexao.setRequestProperty("User-Agent", "Mozilla/5.0")
        val pagina = conexao.inputStream.bufferedReader().use { it.readText() }
        val jsonBruto = Regex(
            "<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>",
            RegexOption.DOT_MATCHES_ALL
        ).find(pagina)?.groupValues?.get(1)
            ?: throw IllegalStateException("spotify-leitura")
        val entidade = JSONObject(jsonBruto)
            .getJSONObject("props").getJSONObject("pageProps")
            .getJSONObject("state").getJSONObject("data")
            .getJSONObject("entity")
        val faixas = mutableListOf<Pair<String, String>>()
        val lista = entidade.optJSONArray("trackList")
        if (lista != null && lista.length() > 0) {
            for (i in 0 until lista.length()) {
                val faixa = lista.optJSONObject(i) ?: continue
                val titulo = faixa.optString("title").trim()
                if (titulo.isEmpty()) continue
                faixas.add(titulo to faixa.optString("subtitle").trim())
            }
        } else {
            val titulo = entidade.optString("name").trim()
                .ifEmpty { entidade.optString("title").trim() }
            val artistas = entidade.optJSONArray("artists")
            val nomes = mutableListOf<String>()
            if (artistas != null) {
                for (i in 0 until artistas.length()) {
                    artistas.optJSONObject(i)?.optString("name")?.trim()
                        ?.takeIf { it.isNotEmpty() }?.let { nomes.add(it) }
                }
            }
            if (titulo.isNotEmpty()) faixas.add(titulo to nomes.joinToString(", "))
        }
        if (faixas.isEmpty()) throw IllegalStateException("spotify-vazio")
        val varias = faixas.size > 1
        return faixas.mapIndexed { i, (titulo, artista) ->
            val busca = if (artista.isNotEmpty()) "$artista - $titulo" else titulo
            val nome = if (varias) {
                String.format(Locale.US, "%02d - %s", i + 1, busca)
            } else busca
            ItemMotor("ytsearch1:$busca", nome)
        }
    }

    private fun mimeDe(nome: String): String =
        when (nome.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            else -> "video/mp4"
        }

    private fun baixarComMotor(
        rawUrl: String, audioOnly: Boolean, aoTerminar: () -> Unit,
        prepararItens: () -> List<ItemMotor>
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 101)
            mostrarEstado("Permita o acesso ao armazenamento e toque no botão novamente.")
            aoTerminar()
            return
        }

        isDownloading = true
        ultimoAudioOnly = audioOnly
        ultimaNotificacaoPct = -1
        ServicoDownload.progresso(this, "Preparando download...", -1)
        setControlsEnabled(false)
        btnRetry.visibility = View.GONE
        ultimoProgresso = 0
        progressBar.progress = 0
        val fonte = MediaSourceRegistry.nomeFonte(rawUrl)
        val textoPreparando = when {
            fonte == "Spotify" -> "Lendo o Spotify"
            audioOnly -> "Preparando áudio MP3"
            else -> "Preparando vídeo MP4"
        } + if (filaDownloads.isNotEmpty()) " (" + filaDownloads.size + " na fila)" else ""
        mostrarEstado(textoPreparando + "...")
        mostrarEtapa(0, textoPreparando, reiniciar = true)

        scope.launch {
            // Pasta estavel por link: se cair a internet, o .part fica e
            // o proximo toque continua de onde parou (--continue).
            val workDir = File(cacheDir, "dl_" + rawUrl.hashCode().toUInt().toString(16))
                .apply { mkdirs() }
            var sucesso = false
            try {
                engineInitJob?.join()
                val salvos = withContext(Dispatchers.IO) {
                    val itens = prepararItens()
                    var falhas = 0
                    var ultimaFalha: Exception? = null
                    itens.forEachIndexed { indice, item ->
                        if (itens.size > 1) {
                            runOnUiThread {
                                mostrarEtapa(
                                    0,
                                    "Preparando ${indice + 1} de ${itens.size}" +
                                        (item.nomeSaida?.let { ": $it" } ?: ""),
                                    reiniciar = true
                                )
                            }
                        }
                        try {
                            try {
                                executarPedido(
                                    pedidoMotor(item.entrada, audioOnly, workDir, false, item.nomeSaida)
                                )
                            } catch (primeiraFalha: Exception) {
                                val msg = primeiraFalha.message.orEmpty()
                                val recusa = MediaSourceRegistry.isYouTubeUrl(rawUrl) &&
                                    (msg.contains("Precondition check failed") ||
                                        msg.contains("HTTP Error 400") ||
                                        msg.contains("HTTP Error 403") ||
                                        msg.contains("Sign in to confirm"))
                                if (!recusa) throw primeiraFalha
                                runCatching {
                                    YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                                }
                                executarPedido(
                                    pedidoMotor(item.entrada, audioOnly, workDir, true, item.nomeSaida)
                                )
                            }
                        } catch (e: Exception) {
                            // Playlist do Spotify: uma faixa que falha nao
                            // derruba as outras; so falha tudo se nenhuma vier.
                            if (itens.size == 1) throw e
                            falhas++
                            ultimaFalha = e
                        }
                    }
                    if (audioOnly) runCatching { embutirCapaEMetadados(workDir) }
                    val arquivos = workDir.listFiles()
                        ?.filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") }
                        .orEmpty()
                    val midias = arquivos.filter {
                        it.extension.lowercase() in listOf(
                            "mp4", "mp3", "m4a", "webm", "mkv", "mov",
                            "opus", "ogg", "wav", "flac",
                            "jpg", "jpeg", "png", "webp", "gif"
                        )
                    }
                    if (midias.isEmpty()) {
                        throw ultimaFalha
                            ?: IllegalStateException("Nenhum arquivo foi gerado.")
                    }
                    val resultado = mutableListOf<Pair<String, String?>>()
                    midias.sortedBy { it.name }.forEach { arquivo ->
                        resultado.add(
                            saveToDownloads(
                                arquivo, audioOnly, mimeDe(arquivo.name),
                                subpastaDoSite(rawUrl)
                            ) to ultimaUriSalva
                        )
                    }
                    // Legendas vao junto, na mesma pasta.
                    arquivos.filter { it.extension.lowercase() in listOf("srt", "vtt") }
                        .forEach { legenda ->
                            runCatching {
                                saveToDownloads(
                                    legenda, false, "application/x-subrip",
                                    subpastaDoSite(rawUrl)
                                )
                            }
                        }
                    resultado
                }

                sucesso = true
                mostrarEtapa(3)
                progressBar.isIndeterminate = false
                progressBar.progress = 100
                val primeiro = salvos.first().first
                avisoBreve(
                    if (salvos.size > 1) "Concluído! " + salvos.size + " arquivos salvos."
                    else "Concluído! Salvo em " + primeiro.substringBeforeLast('/')
                )
                salvos.forEach { (caminho, uriSalva) ->
                    val nome = caminho.substringAfterLast('/')
                    apagarRepetidoAntigo(rawUrl, nome)
                    Historico.adicionar(
                        this@MainActivity,
                        ItemHistorico(
                            link = rawUrl,
                            nomeArquivo = nome,
                            dataMillis = System.currentTimeMillis(),
                            ondeSalvou = caminho,
                            uri = uriSalva,
                            mimeType = mimeDe(nome)
                        )
                    )
                }
                ServicoDownload.fim(
                    this@MainActivity,
                    "Download concluído: " + primeiro.substringAfterLast('/')
                )
                nomePersonalizado = ""
                atualizarRotulosOpcoes()
                mostrarHistorico()
            } catch (e: Exception) {
                ServicoDownload.fim(this@MainActivity, "Não foi possível baixar. Toque para tentar de novo.")
                mostrarEstado(mensagemErroCurta(e, fonte) + " O que já baixou fica guardado para continuar.", erro = true)
                ultimoAudioOnly = audioOnly
                btnRetry.visibility = View.VISIBLE
                // Volta pra frente da fila: Tentar de novo continua do .part.
                filaDownloads.addFirst(rawUrl to audioOnly)
                atualizarRotulosOpcoes()
            } finally {
                if (sucesso) workDir.deleteRecursively()
                isDownloading = false
                setControlsEnabled(true)
                if (sucesso) aoTerminar()
            }
        }
    }


    // Musica reconhecida x audio de video comum (2.8). O info que o
    // motor entrega diz se e musica: artista/faixa/album (musica
    // licenciada, canal Topic, SoundCloud, Bandcamp, busca do
    // Spotify). Musica: grava artista, titulo, album e capa
    // quadrada certa no MP3. Audio de video comum: so a capa
    // quadrada, sem metadado de musica nenhum. Se algo falhar aqui,
    // o MP3 original fica como esta e o download nao cai.
    private fun embutirCapaEMetadados(workDir: File) {
        val ffmpeg = arquivoFfmpeg() ?: return
        val mp3s = workDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() == "mp3" }
            .orEmpty()
        for (mp3 in mp3s) {
            runCatching {
                val base = mp3.nameWithoutExtension
                val info = File(workDir, base + ".info.json")
                    .takeIf { it.isFile }
                    ?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
                val capa = listOf("jpg", "jpeg", "png", "webp")
                    .map { File(workDir, base + "." + it) }
                    .firstOrNull { it.isFile && it.length() > 0 }
                fun campo(nome: String): String =
                    info?.optString(nome)?.trim()
                        ?.takeIf { it.isNotEmpty() && it != "NA" && it != "null" }
                        .orEmpty()
                var artista = campo("artist").ifEmpty { campo("artists") }
                var faixa = campo("track")
                val album = campo("album")
                val genero = campo("genre")
                val ano = campo("release_year")
                    .ifEmpty { campo("release_date").take(4) }
                val categorias = info?.optJSONArray("categories")?.let { arr ->
                    (0 until arr.length()).map { arr.optString(it) }
                }.orEmpty()
                // Busca do Spotify: o nome ja vem "Artista - Musica"
                // (com numero na frente em album/playlist).
                if (artista.isEmpty() || faixa.isEmpty()) {
                    val semNumero = base.replace(Regex("^\\d{2} - "), "")
                    val partes = semNumero.split(" - ", limit = 2)
                    val doSpotify = campo("extractor_key") == "Youtube" &&
                        partes.size == 2 && artista.isEmpty() && faixa.isEmpty() &&
                        categorias.any { it.equals("Music", true) }
                    if (doSpotify) {
                        artista = partes[0].trim()
                        faixa = partes[1].trim()
                    }
                }
                val ehMusica = (artista.isNotEmpty() && faixa.isNotEmpty()) ||
                    album.isNotEmpty() ||
                    (categorias.any { it.equals("Music", true) } &&
                        (artista.isNotEmpty() || faixa.isNotEmpty()))
                if (capa == null && !ehMusica) return@runCatching
                val saida = File(workDir, base + ".tmp.mp3")
                val args = mutableListOf(
                    ffmpeg.absolutePath, "-y", "-i", mp3.absolutePath
                )
                if (capa != null) args.addAll(listOf("-i", capa.absolutePath))
                args.addAll(listOf("-map", "0:a"))
                if (capa != null) {
                    args.addAll(
                        listOf(
                            "-map", "1:v",
                            // Capa quadrada certa: corta o centro no
                            // tamanho do menor lado, sem esticar.
                            "-vf", "crop='min(iw,ih)':'min(iw,ih)',scale='min(800,iw)':'min(800,ih)'",
                            "-c:v", "mjpeg", "-q:v", "3",
                            "-disposition:v", "attached_pic",
                            "-metadata:s:v", "title=Album cover",
                            "-metadata:s:v", "comment=Cover (front)"
                        )
                    )
                }
                args.addAll(listOf("-c:a", "copy", "-map_metadata", "-1",
                    "-id3v2_version", "3"))
                if (ehMusica) {
                    if (faixa.isNotEmpty())
                        args.addAll(listOf("-metadata", "title=" + faixa))
                    if (artista.isNotEmpty())
                        args.addAll(listOf("-metadata", "artist=" + artista))
                    if (album.isNotEmpty())
                        args.addAll(listOf("-metadata", "album=" + album))
                    if (genero.isNotEmpty())
                        args.addAll(listOf("-metadata", "genre=" + genero))
                    if (ano.isNotEmpty())
                        args.addAll(listOf("-metadata", "date=" + ano))
                }
                args.add(saida.absolutePath)
                val processo = ProcessBuilder(args)
                    .redirectErrorStream(true).start()
                processo.inputStream.bufferedReader().readText()
                if (processo.waitFor() == 0 && saida.isFile && saida.length() > 0) {
                    mp3.delete()
                    saida.renameTo(mp3)
                } else {
                    saida.delete()
                }
            }
        }
        // Info e capa soltos nao vao para Downloads: ja estao no MP3.
        workDir.listFiles()?.filter {
            it.name.endsWith(".info.json") ||
                (it.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp") &&
                    mp3s.any { m -> m.nameWithoutExtension == it.nameWithoutExtension })
        }?.forEach { it.delete() }
    }

    private fun mensagemErroCurta(e: Exception, fonte: String? = null): String {
        val msg = e.message.orEmpty()
        val nome = fonte ?: "site"
        return when {
            msg.startsWith("spotify-") ->
                "Não consegui ler esse link do Spotify. Confira se é música, álbum ou playlist pública."
            msg.contains("Precondition check failed") || msg.contains("HTTP Error 400") ->
                "O YouTube recusou o download agora. Toque em Tentar de novo."
            msg.contains("Sign in to confirm") && fonte == "YouTube" ->
                "O YouTube bloqueou este download. Toque em Tentar de novo mais tarde."
            msg.contains("login", true) || msg.contains("cookies", true) ||
                msg.contains("Sign in", true) || msg.contains("log in", true) ->
                "O $nome pediu login para baixar isso. Sem login não dá."
            msg.contains("rate-limit", true) || msg.contains("rate limit", true) ||
                msg.contains("HTTP Error 429") ->
                "O $nome limitou os downloads agora. Tente de novo mais tarde."
            msg.contains("HTTP Error 403") ->
                "O $nome bloqueou este download. Toque em Tentar de novo mais tarde."
            msg.contains("Private", true) || msg.contains("unavailable", true) ||
                msg.contains("not available", true) ->
                "Isso não está disponível ou é privado no $nome."
            msg.contains("Unsupported URL", true) || msg.contains("No video formats", true) ->
                "Não achei vídeo, música ou foto para baixar nesse link."
            msg.contains("Requested format is not available", true) ->
                "Esse link não tem esse tipo. Tente o outro botão (MP4/MP3)."
            msg.contains("is live", true) || msg.contains("live event", true) ->
                "Isso ainda está ao vivo. Baixe depois que a live terminar."
            else -> "Não foi possível baixar do $nome. Toque em Tentar de novo."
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

        val subpasta = subpastaDoSite(rawUrl)
        mostrarEstado("Preparando download...")
        mostrarEtapa(0, "Preparando download", reiniciar = true)
        if (Aria2DownloadService.isSupported(this)) {
            try {
                Aria2DownloadService.start(this, rawUrl, media, subpasta)
                registrarDireto(rawUrl, media)
                mostrarEtapa(2)
                progressBar.isIndeterminate = true
                statusText.text = "Baixando em segundo plano. O progresso aparece nas notificações."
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
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Baixar/" + subpasta + "/" + media.fileName)
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)
            registrarDireto(rawUrl, media)
            mostrarEtapa(2)
            progressBar.isIndeterminate = true
            statusText.text = "Baixando em segundo plano. Veja o andamento nas notificações.\nArquivo: Downloads/Baixar/" + subpasta + "/" + media.fileName
        } catch (e: Exception) {
            statusText.text = "Não foi possível iniciar o download: " + e.message
        }
    }


    // Pasta por site (2.5): Downloads/Baixar/YouTube, /Spotify etc.
    private fun subpastaDoSite(url: String): String =
        MediaSourceRegistry.nomeFonte(url) ?: "Outros sites"

    // Repetido (2.5): baixar de novo o mesmo link com o mesmo nome
    // apaga o arquivo antigo em vez de acumular copia.
    private fun apagarRepetidoAntigo(link: String, nome: String) {
        val antigos = Historico.listar(this).filter {
            it.link == link && it.nomeArquivo == nome
        }
        antigos.forEach { antigo ->
            antigo.uri?.let { uri ->
                runCatching { contentResolver.delete(Uri.parse(uri), null, null) }
            }
        }
        if (antigos.isNotEmpty()) Historico.removerVarios(this, antigos)
    }

    // Limpeza manual nas configuracoes: mesmo nome de arquivo mais de
    // uma vez no historico, fica o mais novo e os outros saem.
    private fun apagarRepetidos() {
        val itens = Historico.listar(this)
        val repetidos = itens.groupBy { it.nomeArquivo.lowercase() }
            .values.flatMap { grupo -> grupo.drop(1) }
        if (repetidos.isEmpty()) {
            avisoBreve("Nenhum arquivo repetido.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Apagar repetidos?")
            .setMessage(
                repetidos.size.toString() +
                    if (repetidos.size == 1) " arquivo repetido vai ser apagado. Fica o mais novo de cada nome."
                    else " arquivos repetidos vão ser apagados. Fica o mais novo de cada nome."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar") { _, _ ->
                repetidos.forEach { item ->
                    item.uri?.let { uri ->
                        runCatching { contentResolver.delete(Uri.parse(uri), null, null) }
                    }
                }
                Historico.removerVarios(this, repetidos)
                mostrarHistorico()
                avisoBreve("Repetidos apagados: " + repetidos.size + ".")
                abrirConfiguracoes()
            }
            .show().also { estilizarDialogo(it) }
    }

    private fun saveToDownloads(
        sourceFile: File,
        audioOnly: Boolean,
        mimeInformado: String? = null,
        subpasta: String? = null
    ): String {
        val mimeType = mimeInformado ?: if (audioOnly) "audio/mpeg" else "video/mp4"
        val fileName = sourceFile.name

        // Pasta escolhida por ele nas configuracoes, se tiver.
        val pastaUri = getSharedPreferences("baixar", Context.MODE_PRIVATE)
            .getString("pasta_uri", null)
        if (pastaUri != null) {
            val arvore = Uri.parse(pastaUri)
            val docId = DocumentsContract.getTreeDocumentId(arvore)
            var pai = DocumentsContract.buildDocumentUriUsingTree(arvore, docId)
            if (subpasta != null) {
                pai = runCatching {
                    val filhos = DocumentsContract.buildChildDocumentsUriUsingTree(arvore, docId)
                    var achada: Uri? = null
                    contentResolver.query(
                        filhos,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE
                        ), null, null, null
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            if (cursor.getString(1) == subpasta &&
                                cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                            ) {
                                achada = DocumentsContract.buildDocumentUriUsingTree(
                                    arvore, cursor.getString(0)
                                )
                                break
                            }
                        }
                    }
                    achada ?: DocumentsContract.createDocument(
                        contentResolver, pai,
                        DocumentsContract.Document.MIME_TYPE_DIR, subpasta
                    ) ?: pai
                }.getOrDefault(pai)
            }
            val novo = DocumentsContract.createDocument(
                contentResolver, pai, mimeType, fileName
            ) ?: throw IllegalStateException("Falha ao criar arquivo na pasta escolhida.")
            contentResolver.openOutputStream(novo)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Falha ao gravar arquivo.")
            ultimaUriSalva = novo.toString()
            return "Pasta escolhida/" + (subpasta?.let { "$it/" } ?: "") + fileName
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Baixar" + (subpasta?.let { "/$it" } ?: ""))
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
            return "Downloads/Baixar/" + (subpasta?.let { "$it/" } ?: "") + fileName
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                if (subpasta != null) "Baixar/$subpasta" else "Baixar"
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
                ondeSalvou = "Downloads/Baixar/" + subpastaDoSite(rawUrl) + "/" + media.fileName,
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
        val todos = Historico.listar(this)
        val itens = if (buscaHistorico.isEmpty()) todos
            else todos.filter { it.nomeArquivo.contains(buscaHistorico, ignoreCase = true) }
        btnVerTudo.visibility = if (itens.isNotEmpty()) View.VISIBLE else View.GONE
        btnVerTudo.text = if (historicoExpandido) "Ver menos" else "Ver tudo (" + todos.size + ")"
        if (itens.isEmpty()) {
            // Estado vazio desenhado (2.5): icone, titulo e o caminho.
            val vazio = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = superficie(20)
                setPadding(dp(24), dp(28), dp(24), dp(28))
            }
            vazio.addView(iconeSolto(
                if (buscaHistorico.isEmpty()) R.drawable.ic_download else R.drawable.ic_search,
                APAGADO, 40, arredondado(ACENTO_FUNDO, 999)
            ).apply { setPadding(dp(10), dp(10), dp(10), dp(10)) })
            vazio.addView(TextView(this).apply {
                text = if (buscaHistorico.isEmpty()) "Nada baixado ainda"
                    else "Nada com esse nome"
                estilo(16f, TEXTO, 700)
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, 0)
            })
            vazio.addView(TextView(this).apply {
                text = if (buscaHistorico.isEmpty())
                    "Cole um link e toque em Baixar. O que baixar aparece aqui, com a tela do vídeo ou da música."
                    else "Tente outro nome ou limpe a busca para ver tudo."
                estilo(13f, APAGADO, 400)
                setLineSpacing(0f, 1.35f)
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            })
            historicoBox.addView(vazio)
            return
        }
        val visiveis = if (historicoExpandido) itens else itens.take(5)
        visiveis.forEachIndexed { indice, item ->
            val cartao = cartaoHistorico(item)
            historicoBox.addView(cartao)
            animarEntrada(cartao, (indice * 45).toLong())
        }
    }

    private fun formatarTempo(ms: Int): String {
        val seg = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", seg / 60, seg % 60)
    }

    // Etapas do download (2.7), na ordem do Fernando:
    // 0 preparando, 1 convertendo, 2 baixando, 3 pronto.
    // So a etapa atual acende (o motor baixa antes de converter,
    // entao marcar as anteriores como feitas mentiria na tela);
    // no pronto, todas acendem. Preparando/convertendo mostram
    // porcentagem andando pelo tempo (estimada ate 99%).
    private fun mostrarEtapa(
        etapa: Int, baseTexto: String? = null, reiniciar: Boolean = false
    ) {
        if (!::carregamentoEtapa.isInitialized) return
        val trocou = etapa != etapaAtual
        etapaAtual = etapa
        if (baseTexto != null) etapaBaseTexto = baseTexto
        rotulosEtapas.forEachIndexed { i, rotulo ->
            when {
                etapa == 3 || i == etapa -> {
                    rotulo.setTextColor(TEXTO)
                    rotulo.background = arredondado(CARTAO_ALTO, 999)
                }
                else -> {
                    rotulo.setTextColor(APAGADO)
                    rotulo.background = arredondado(CARTAO, 999)
                }
            }
        }
        carregamentoEtapa.visibility =
            if (etapa in 0..2) View.VISIBLE else View.GONE
        if (etapa == 0 || etapa == 1) {
            if (trocou || reiniciar) {
                etapaInicioMs = System.currentTimeMillis()
                etapaPct = -1
                etapaPctReal = 0
                ultimaNotificacaoPct = -1
            }
            relogioEtapa.removeCallbacks(atualizarEtapaEstimada)
            relogioEtapa.post(atualizarEtapaEstimada)
        } else {
            relogioEtapa.removeCallbacks(atualizarEtapaEstimada)
            if (etapa == 3 && ::progressBar.isInitialized) {
                progressBar.isIndeterminate = false
            }
        }
    }

    private fun pararEtapaEstimada() {
        relogioEtapa.removeCallbacks(atualizarEtapaEstimada)
        if (etapaAtual == 0 || etapaAtual == 1) etapaAtual = -1
    }

    private fun formatarRestante(segundos: Long): String = when {
        segundos < 60 -> "${segundos}s"
        segundos < 3600 -> "${segundos / 60}min ${segundos % 60}s"
        else -> "${segundos / 3600}h ${(segundos % 3600) / 60}min"
    }

    private fun avisoBreve(texto: String) {
        // Aviso breve: aparece e some sozinho, sem ficar fixo na tela.
        pararEtapaEstimada()
        relogio.removeCallbacks(esconderAviso)
        cartaoEstado.visibility = View.VISIBLE
        animarEntrada(cartaoEstado)
        if (::carregamentoEtapa.isInitialized) {
            carregamentoEtapa.visibility = View.GONE
        }
        if (::progressBar.isInitialized) progressBar.isIndeterminate = false
        statusText.text = texto
        val visto = resources.getDrawable(R.drawable.ic_check, theme).mutate()
        visto.setTint(VERDE); visto.setBounds(0, 0, dp(20), dp(20))
        statusText.setCompoundDrawables(visto, null, null, null)
        statusText.compoundDrawablePadding = dp(8)
        relogio.postDelayed(esconderAviso, 3500)
    }

    private fun mostrarEstado(texto: String, erro: Boolean = false) {
        relogio.removeCallbacks(esconderAviso)
        if (cartaoEstado.visibility != View.VISIBLE) animarEntrada(cartaoEstado)
        cartaoEstado.visibility = View.VISIBLE
        // Estado de erro desenhado (2.5): icone de alerta no tema,
        // sem cor fora do branco/preto nos temas puros.
        if (erro) {
            pararEtapaEstimada()
            val alerta = resources.getDrawable(R.drawable.ic_alerta, theme).mutate()
            alerta.setTint(VERMELHO); alerta.setBounds(0, 0, dp(20), dp(20))
            statusText.setCompoundDrawables(alerta, null, null, null)
            statusText.compoundDrawablePadding = dp(8)
            if (::carregamentoEtapa.isInitialized) {
                carregamentoEtapa.visibility = View.GONE
            }
            progressBar.isIndeterminate = false
            progressBar.progress = 0
        } else {
            statusText.setCompoundDrawables(null, null, null, null)
        }
        statusText.text = texto
    }

    // ---------- Paginas em tela inteira: configuracoes e historico ----------

    private fun fecharPagina() {
        paginaAtual = null
        pararPlayers()
        paginaBox.visibility = View.GONE
        paginaBox.removeAllViews()
    }

    private fun mostrarPagina(nome: String, conteudo: LinearLayout) {
        paginaAtual = nome
        paginaBox.removeAllViews()
        val rolagemPagina = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        rolagemPagina.addView(conteudo)
        paginaBox.addView(rolagemPagina)
        paginaBox.visibility = View.VISIBLE
        paginaBox.alpha = 0f
        paginaBox.translationX = dp(24).toFloat()
        paginaBox.animate().alpha(1f).translationX(0f).setDuration(240)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun cabecalhoPagina(titulo: String, voltar: () -> Unit): LinearLayout {
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        linha.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(TEXTO)
            contentDescription = "Voltar"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = tocavel(superficie(14), 14)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener { voltar() }
        })
        linha.addView(TextView(this).apply {
            text = titulo
            estilo(24f, TEXTO, 800, -0.01f)
            setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        })
        return linha
    }

    private fun linhaOpcao(
        icone: Int, titulo: String, subtitulo: String,
        selo: String? = null, acao: () -> Unit
    ): LinearLayout {
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = tocavel(superficie(18), 18)
            elevation = dp(2).toFloat()
            setPadding(dp(14), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(68)
            ).apply { bottomMargin = dp(10) }
            setOnClickListener { acao() }
        }
        linha.addView(ImageView(this).apply {
            setImageResource(icone)
            setColorFilter(AZUL_CLARO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = arredondado(ACENTO_FUNDO, 14)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        })
        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        textos.addView(TextView(this).apply {
            text = titulo
            estilo(15.5f, TEXTO, 600)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        textos.addView(TextView(this).apply {
            text = subtitulo
            estilo(12.5f, APAGADO, 400)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        })
        linha.addView(textos)
        if (selo != null) {
            linha.addView(TextView(this).apply {
                text = selo
                estilo(11.5f, AZUL_CLARO, 700)
                background = arredondado(ACENTO_FUNDO, 999)
                setPadding(dp(9), dp(4), dp(9), dp(4))
            })
        } else {
            linha.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron)
                setColorFilter(APAGADO)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            })
        }
        return linha
    }

    private fun abrirConfiguracoes() {
        val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
        val soWifi = prefs.getBoolean("so_wifi", false)
        val agendarWifi = prefs.getBoolean("agendar_wifi", false)
        val agendados = totalAgendados()
        val temPasta = prefs.getString("pasta_uri", null) != null
        val totalHistorico = Historico.listar(this).size
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        pagina.addView(cabecalhoPagina("Configurações") { fecharPagina() })
        pagina.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(20))
        })
        // Ordem por importancia (2.8): o que ele usa mais primeiro.
        pagina.addView(linhaOpcao(
            R.drawable.ic_history, "Histórico",
            if (totalHistorico == 1) "1 arquivo baixado" else "$totalHistorico arquivos baixados"
        ) { abrirHistorico() })
        pagina.addView(linhaOpcao(
            R.drawable.ic_folder, "Pasta de destino",
            if (temPasta) "Escolhida por você" else "Downloads/Baixar"
        ) {
            runCatching {
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        )
                    }, 88
                )
            }.onFailure { mostrarEstado("Não foi possível abrir o seletor de pasta.") }
        })
        if (temPasta) {
            pagina.addView(linhaOpcao(
                R.drawable.ic_folder, "Voltar para Downloads",
                "Pasta padrão: Downloads/Baixar"
            ) {
                prefs.edit().remove("pasta_uri").apply()
                abrirConfiguracoes()
            })
        }
        pagina.addView(linhaOpcao(
            R.drawable.ic_tema, "Personalização",
            "Fonte e temas do aplicativo"
        ) { abrirPersonalizacao() })
        pagina.addView(linhaOpcao(
            R.drawable.ic_wifi, "Baixar só no Wi-Fi",
            "Não usa os dados móveis para baixar",
            if (soWifi) "Ligado" else "Desligado"
        ) {
            prefs.edit().putBoolean("so_wifi", !soWifi).apply()
            abrirConfiguracoes()
        })
        pagina.addView(linhaOpcao(
            R.drawable.ic_wifi, "Agendar para o Wi-Fi",
            if (agendados > 0) "$agendados esperando o Wi-Fi voltar"
                else "Sem Wi-Fi, guarda e baixa quando voltar",
            if (agendarWifi) "Ligado" else "Desligado"
        ) {
            prefs.edit().putBoolean("agendar_wifi", !agendarWifi).apply()
            abrirConfiguracoes()
            verificarAgendados()
        })
        pagina.addView(linhaOpcao(
            R.drawable.ic_storage, "Espaço livre no celular",
            String.format(Locale.US, "%.1f GB livres", espacoLivreGb()),
            versaoAtual()
        ) { })
        pagina.addView(linhaOpcao(
            R.drawable.ic_play, "Tutorial",
            "Como usar o aplicativo, passo a passo"
        ) { mostrarTutorial(0, primeiraVez = false) })
        pagina.addView(linhaOpcao(
            R.drawable.ic_opcoes, "Funções do aplicativo",
            "Tudo que o Baixar faz"
        ) { abrirFuncoes() })
        pagina.addView(linhaOpcao(
            R.drawable.ic_refresh, "Atualizar motor",
            "Baixa a versão mais nova do yt-dlp"
        ) { fecharPagina(); updateEngine() })
        pagina.addView(linhaOpcao(
            R.drawable.ic_refresh, "Atualizar o app",
            "Versão atual " + versaoAtual() + " · toca para procurar nova"
        ) { verificarAtualizacaoApp(silencioso = false) })
        pagina.addView(linhaOpcao(
            R.drawable.ic_trash, "Apagar repetidos",
            "Mesmo nome mais de uma vez: fica o mais novo"
        ) { apagarRepetidos() })
        mostrarPagina("configuracoes", pagina)
    }


    // ---------- Tutorial da primeira vez (2.6) ----------

    private data class PassoTutorial(
        val icone: Int, val titulo: String, val texto: String
    )

    private val passosTutorial = listOf(
        PassoTutorial(
            R.drawable.ic_link, "Cole o link",
            "Copie o link do vídeo, da música ou da foto e cole aqui " +
                "no campo da tela inicial. Funciona com YouTube, " +
                "Instagram, TikTok, Facebook, X, Spotify e muitos " +
                "outros sites. Também dá para compartilhar o link de " +
                "outro aplicativo direto para o Baixar."
        ),
        PassoTutorial(
            R.drawable.ic_download, "Toque em BAIXAR",
            "Toque no botão BAIXAR e escolha MP4 para vídeo ou MP3 " +
                "para só o áudio. Antes de baixar, a prévia mostra a " +
                "capa, o título e o tamanho de cada qualidade."
        ),
        PassoTutorial(
            R.drawable.ic_opcoes, "Ajuste nas Opções",
            "No botão Opções você escolhe a qualidade, baixa a " +
                "playlist inteira, só um trecho, a legenda, muda o " +
                "nome do arquivo e põe vários links na fila."
        ),
        PassoTutorial(
            R.drawable.ic_refresh, "Acompanhe as etapas",
            "O aplicativo mostra preparando, baixando, convertendo " +
                "e pronto, com a velocidade e o tempo que falta. " +
                "Pode minimizar: o download continua em segundo plano " +
                "e a notificação avisa quando terminar."
        ),
        PassoTutorial(
            R.drawable.ic_history, "Ache no Histórico",
            "Os arquivos ficam em Downloads/Baixar, separados por " +
                "site. Nas Configurações, o Histórico abre, " +
                "compartilha, converte e apaga cada arquivo. Lá " +
                "também ficam os temas, as fontes e todas as funções."
        )
    )

    private fun concluirTutorial() {
        getSharedPreferences("baixar", Context.MODE_PRIVATE).edit()
            .putBoolean("tutorial_visto", true).apply()
        fecharPagina()
    }

    private fun mostrarTutorial(passo: Int, primeiraVez: Boolean) {
        val atual = passo.coerceIn(0, passosTutorial.lastIndex)
        val item = passosTutorial[atual]
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(20), dp(24), dp(28))
        }
        pagina.addView(TextView(this).apply {
            text = if (primeiraVez) "Bem-vindo ao Baixar" else "Tutorial"
            estilo(26f, TEXTO, 800, -0.01f)
            gravity = Gravity.CENTER
        })
        pagina.addView(TextView(this).apply {
            text = "Passo ${atual + 1} de ${passosTutorial.size}"
            estilo(13f, APAGADO, 500)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        pagina.addView(ImageView(this).apply {
            setImageResource(item.icone)
            setColorFilter(AZUL_CLARO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(28), dp(28), dp(28), dp(28))
            background = arredondado(ACENTO_FUNDO, 999)
            layoutParams = LinearLayout.LayoutParams(dp(120), dp(120))
                .apply { topMargin = dp(36) }
        })
        pagina.addView(TextView(this).apply {
            text = item.titulo
            estilo(22f, TEXTO, 800)
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        })
        pagina.addView(TextView(this).apply {
            text = item.texto
            estilo(15.5f, SUAVE, 400)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.4f)
            setPadding(0, dp(12), 0, 0)
        })
        // Bolinhas do passo.
        val bolinhas = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(32) }
        }
        passosTutorial.indices.forEach { i ->
            bolinhas.addView(View(this).apply {
                background = arredondado(if (i == atual) AZUL else BORDA, 999)
                layoutParams = LinearLayout.LayoutParams(
                    dp(if (i == atual) 22 else 8), dp(8)
                ).apply { marginStart = dp(4); marginEnd = dp(4) }
            })
        }
        pagina.addView(bolinhas)
        val botoes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(28) }
        }
        if (atual > 0) {
            botoes.addView(botao("Voltar", superficie(16), 52, 15f).apply {
                setTextColor(TEXTO)
                layoutParams = LinearLayout.LayoutParams(
                    0, dp(52), 1f
                ).apply { marginEnd = dp(10) }
                setOnClickListener { mostrarTutorial(atual - 1, primeiraVez) }
            })
        } else if (primeiraVez) {
            botoes.addView(botao("Pular", superficie(16), 52, 15f).apply {
                setTextColor(TEXTO)
                layoutParams = LinearLayout.LayoutParams(
                    0, dp(52), 1f
                ).apply { marginEnd = dp(10) }
                setOnClickListener { concluirTutorial() }
            })
        }
        val ultimo = atual == passosTutorial.lastIndex
        botoes.addView(botao(
            if (ultimo) "Começar" else "Próximo",
            superficie(16), 52, 15f
        ).apply {
            setTextColor(TEXTO)
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
            setOnClickListener {
                if (ultimo) {
                    if (primeiraVez) concluirTutorial()
                    else abrirConfiguracoes()
                } else {
                    mostrarTutorial(atual + 1, primeiraVez)
                }
            }
        })
        pagina.addView(botoes)
        mostrarPagina("tutorial", pagina)
    }

    // ---------- Funcoes do aplicativo (2.6) ----------

    private fun tituloSecaoFuncoes(texto: String): TextView =
        TextView(this).apply {
            text = texto
            estilo(13f, AZUL_CLARO, 700, 0.08f)
            setPadding(dp(4), dp(18), 0, dp(8))
        }

    private fun linhaFuncao(
        icone: Int, titulo: String, descricao: String,
        acao: (() -> Unit)? = null
    ): LinearLayout {
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = tocavel(superficie(18), 18)
            elevation = dp(2).toFloat()
            setPadding(dp(14), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            if (acao != null) setOnClickListener { acao() }
        }
        linha.addView(ImageView(this).apply {
            setImageResource(icone)
            setColorFilter(AZUL_CLARO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = arredondado(ACENTO_FUNDO, 14)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        })
        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        textos.addView(TextView(this).apply {
            text = titulo
            estilo(15.5f, TEXTO, 600)
        })
        textos.addView(TextView(this).apply {
            text = descricao
            estilo(12.5f, APAGADO, 400)
            setLineSpacing(0f, 1.35f)
            setPadding(0, dp(2), 0, 0)
        })
        linha.addView(textos)
        if (acao != null) {
            linha.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron)
                setColorFilter(APAGADO)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                    .apply { gravity = Gravity.CENTER_VERTICAL }
            })
        }
        return linha
    }

    private fun abrirFuncoes() {
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        pagina.addView(cabecalhoPagina("Funções do aplicativo") {
            abrirConfiguracoes()
        })
        pagina.addView(tituloSecaoFuncoes("BAIXAR"))
        pagina.addView(linhaFuncao(
            R.drawable.ic_link, "Baixar de muitos sites",
            "YouTube, Instagram, TikTok, Facebook, X, SoundCloud, " +
                "Vimeo, Twitch, podcast, Reddit, Pinterest, " +
                "Dailymotion, Bandcamp, Kwai, Threads e lives já " +
                "encerradas, tudo pelo mesmo campo de link."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_music, "Link do Spotify",
            "Cole o link da música, do álbum ou da playlist: o " +
                "aplicativo lê o nome e o artista e baixa o áudio " +
                "em MP3, com capa e nome certinhos."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_video, "MP4 ou MP3",
            "MP4 baixa o vídeo; MP3 baixa só o áudio de qualquer " +
                "vídeo. Foto, PDF, APK e outros arquivos diretos " +
                "também baixam pelo link."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_search, "Prévia do link",
            "Ao colar, mostra capa, título, duração e o tamanho " +
                "de cada qualidade antes de baixar."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_opcoes, "Opções de download",
            "Qualidade com tamanho, playlist inteira, só um " +
                "trecho do vídeo, legenda em português ou inglês, " +
                "nome do arquivo e fila com vários links."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_share, "Compartilhar para o Baixar",
            "Em outro aplicativo, toque em compartilhar e escolha " +
                "o Baixar: o link já vem preenchido. Link copiado " +
                "também é reconhecido ao abrir o aplicativo."
        ))
        pagina.addView(tituloSecaoFuncoes("DURANTE O DOWNLOAD"))
        pagina.addView(linhaFuncao(
            R.drawable.ic_refresh, "Etapas e tempo que falta",
            "Mostra preparando, baixando, convertendo e pronto, " +
                "com carregamento visual, velocidade e tempo " +
                "restante. Quando dá, baixa direto no formato " +
                "certo e pula a conversão."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_download, "Segundo plano com notificação",
            "Pode minimizar ou usar outro aplicativo: o download " +
                "continua e a notificação mostra o progresso e " +
                "avisa quando terminar."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_wifi, "Wi-Fi e internet que cai",
            "Baixar só no Wi-Fi, agendar para baixar quando o " +
                "Wi-Fi voltar e continuar de onde parou se a " +
                "internet cair no meio."
        ))
        pagina.addView(tituloSecaoFuncoes("ARQUIVOS"))
        pagina.addView(linhaFuncao(
            R.drawable.ic_folder, "Pasta por site",
            "Salva em Downloads/Baixar separado por site, como " +
                "YouTube e Spotify, ou na pasta que você escolher " +
                "nas Configurações."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_history, "Histórico com player",
            "Busca pelo nome, assiste ao vídeo com tela cheia, " +
                "ouve a música, abre, compartilha, converte o " +
                "formato e apaga com confirmação."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_trash, "Apagar repetidos",
            "Baixar de novo o mesmo link troca o arquivo antigo, " +
                "e nas Configurações dá para limpar os duplicados."
        ))
        pagina.addView(tituloSecaoFuncoes("APARÊNCIA E AJUSTES"))
        pagina.addView(linhaFuncao(
            R.drawable.ic_tema, "Temas e fontes",
            "Temas branco, preto, azul marinho, roxo, verde, " +
                "vermelho e automático, e oito fontes para " +
                "escolher em Configurações, em Personalização."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_refresh, "Atualizações",
            "O motor de download se atualiza sozinho dentro do " +
                "aplicativo, e o próprio Baixar procura versão " +
                "nova e instala por cima, sem desinstalar."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_storage, "Espaço livre e atalhos",
            "Mostra o espaço livre do celular nas Configurações " +
                "e tem atalhos na tela inicial: segure o ícone do " +
                "Baixar para colar e baixar ou abrir o histórico."
        ))
        pagina.addView(linhaFuncao(
            R.drawable.ic_play, "Tutorial",
            "Passo a passo de como usar o aplicativo, igual ao " +
                "da primeira vez que instala."
        ) { mostrarTutorial(0, primeiraVez = false) })
        mostrarPagina("funcoes", pagina)
    }

    // Escolher a fonte: cada opcao aparece escrita nela mesma.

    // Fonte e Temas juntos (2.8), dentro de Personalizacao.
    private fun abrirPersonalizacao() {
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        pagina.addView(cabecalhoPagina("Personalização") { abrirConfiguracoes() })
        pagina.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(20))
        })
        pagina.addView(linhaOpcao(
            R.drawable.ic_fonte, "Fonte",
            familias.firstOrNull { it.first == familiaAtual }?.second ?: "Manrope"
        ) { abrirSeletorFonte() })
        pagina.addView(linhaOpcao(
            R.drawable.ic_tema, "Temas",
            temas.firstOrNull { it.first == temaAtual }?.second ?: "Azul marinho"
        ) { abrirSeletorTema() })
        mostrarPagina("personalizacao", pagina)
    }

    private fun abrirSeletorFonte() {
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        pagina.addView(cabecalhoPagina("Fonte") { abrirPersonalizacao() })
        pagina.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(20))
        })
        for ((id, nome) in familias) {
            val atual = id == familiaAtual
            val linha = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = tocavel(
                    if (atual) gradienteVertical(
                        intArrayOf(CARTAO_ALTO, CARTAO), 18, AZUL
                    ) else superficie(18), 18
                )
                elevation = dp(2).toFloat()
                setPadding(dp(16), dp(12), dp(12), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    if (!atual) {
                        familiaAtual = id
                        getSharedPreferences("baixar", Context.MODE_PRIVATE).edit()
                            .putString("fonte", id).apply()
                        reconstruir { abrirSeletorFonte() }
                    }
                }
            }
            val textos = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }
            textos.addView(TextView(this).apply {
                text = nome
                textSize = 18f
                setTextColor(TEXTO)
                typeface = fonteDe(id, 700)
                includeFontPadding = false
            })
            textos.addView(TextView(this).apply {
                text = "Baixar vídeo MP4 · 1080p · 45,2 MB"
                textSize = 13f
                setTextColor(APAGADO)
                typeface = fonteDe(id, 400)
                includeFontPadding = false
                setPadding(0, dp(3), 0, 0)
            })
            linha.addView(textos)
            if (atual) {
                linha.addView(TextView(this).apply {
                    text = "Atual"
                    estilo(11.5f, AZUL_CLARO, 700)
                    background = arredondado(ACENTO_FUNDO, 999)
                    setPadding(dp(9), dp(4), dp(9), dp(4))
                })
            }
            pagina.addView(linha)
        }
        mostrarPagina("fonte", pagina)
    }

    // Escolher o tema: bolinha com a cor de cada um.
    private fun abrirSeletorTema() {
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        pagina.addView(cabecalhoPagina("Temas") { abrirPersonalizacao() })
        pagina.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(20))
        })
        for ((id, nome, descricao) in temas) {
            val atual = id == temaAtual
            val amostra = paletaDoTema(id)
            val linha = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = tocavel(
                    if (atual) gradienteVertical(
                        intArrayOf(CARTAO_ALTO, CARTAO), 18, AZUL
                    ) else superficie(18), 18
                )
                elevation = dp(2).toFloat()
                setPadding(dp(14), dp(12), dp(12), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    if (!atual) {
                        temaAtual = id
                        paleta = paletaDoTema(id)
                        getSharedPreferences("baixar", Context.MODE_PRIVATE).edit()
                            .putString("tema", id).apply()
                        reconstruir { abrirSeletorTema() }
                    }
                }
            }
            linha.addView(View(this).apply {
                background = gradiente(
                    intArrayOf(amostra.fundoTopo, amostra.acento), 999
                ).apply { setStroke(dp(1), BORDA) }
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            })
            val textos = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }
            textos.addView(TextView(this).apply {
                text = nome
                estilo(15.5f, TEXTO, 600)
            })
            textos.addView(TextView(this).apply {
                text = descricao
                estilo(12.5f, APAGADO, 400)
                setPadding(0, dp(2), 0, 0)
            })
            linha.addView(textos)
            if (atual) {
                linha.addView(TextView(this).apply {
                    text = "Atual"
                    estilo(11.5f, AZUL_CLARO, 700)
                    background = arredondado(ACENTO_FUNDO, 999)
                    setPadding(dp(9), dp(4), dp(9), dp(4))
                })
            }
            pagina.addView(linha)
        }
        mostrarPagina("temas", pagina)
    }

    private fun abrirHistorico() {
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        val cabecalho = cabecalhoPagina("Histórico") { abrirConfiguracoes() }
        (btnVerTudo.parent as? ViewGroup)?.removeView(btnVerTudo)
        cabecalho.addView(btnVerTudo)
        pagina.addView(cabecalho)
        pagina.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(16))
        })
        (caixaBuscaHistorico.parent as? ViewGroup)?.removeView(caixaBuscaHistorico)
        pagina.addView(caixaBuscaHistorico)
        (historicoBox.parent as? ViewGroup)?.removeView(historicoBox)
        pagina.addView(historicoBox)
        mostrarPagina("historico", pagina)
        mostrarHistorico()
    }

    private fun cartaoHistorico(item: ItemHistorico): LinearLayout {
        val ehVideo = item.mimeType.startsWith("video")
        // Cartao compacto 1.7: uma linha so (miniatura + titulo/meta +
        // tres pontinhos). Sem a fileira de 4 botoes que ocupava a largura.
        val cartao = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = superficie(20)
            elevation = dp(3).toFloat()
            setPadding(dp(12), dp(12), dp(8), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        // Player do item: abre aqui dentro do cartao ao tocar na miniatura.
        val caixaPlayer = FrameLayout(this).apply {
            background = arredondado(Color.BLACK, 16)
            clipToOutline = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(196)
            ).apply { bottomMargin = dp(12); marginEnd = dp(4) }
        }
        cartao.addView(caixaPlayer)

        val linhaTopo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val miniatura = FrameLayout(this).apply {
            background = if (ehVideo) arredondado(Color.BLACK, 14)
                else gradiente(
                    if (paleta.monocromatico) intArrayOf(ACENTO_FUNDO, ACENTO_FUNDO)
                    else intArrayOf(ROXO, AZUL), 14
                )
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            visibility = if (ehVideo) View.GONE else View.VISIBLE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val play = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            setColorFilter(TEXTO)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = arredondado(Color.parseColor("#8C000000"), 999)
            layoutParams = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER)
        }
        val duracao = TextView(this).apply {
            estilo(9.5f, TEXTO, 500)
            background = arredondado(Color.parseColor("#B3000000"), 6)
            setPadding(dp(5), dp(2), dp(5), dp(2))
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

        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        coluna.addView(TextView(this).apply {
            text = item.nomeArquivo
            estilo(14.5f, TEXTO, 500)
            setLineSpacing(0f, 1.22f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        val linhaMeta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val formatoData = SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale("pt", "BR"))
        linhaMeta.addView(TextView(this).apply {
            text = formatoData.format(Date(item.dataMillis))
            estilo(11.5f, APAGADO, 400)
            maxLines = 1
        })
        val tamanho = TextView(this).apply {
            estilo(10.5f, SUAVE, 500)
            background = arredondado(ACENTO_FUNDO, 999)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
        }
        linhaMeta.addView(tamanho)
        coluna.addView(linhaMeta)
        linhaTopo.addView(coluna)

        // Tres pontinhos: abrir/compartilhar/converter/apagar moram aqui.
        val mais = ImageView(this).apply {
            setImageResource(R.drawable.ic_more)
            setColorFilter(APAGADO)
            contentDescription = "Opções"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = tocavel(arredondado(Color.TRANSPARENT, 999), 999)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener { menuItemHistorico(item) }
        }
        linhaTopo.addView(mais)
        miniatura.setOnClickListener { tocarItem(item, caixaPlayer, play) }
        coluna.setOnClickListener { tocarItem(item, caixaPlayer, play) }
        cartao.addView(linhaTopo)
        carregarMiniatura(item, capa, simbolo, duracao, tamanho)
        return cartao
    }

    // Menu de opcoes do item (tres pontinhos): folha escura com icone + texto.
    private fun menuItemHistorico(item: ItemHistorico) {
        val caixa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = superficie(24)
            setPadding(dp(8), dp(16), dp(8), dp(8))
        }
        caixa.addView(TextView(this).apply {
            text = item.nomeArquivo
            estilo(14f, TEXTO, 500)
            setLineSpacing(0f, 1.25f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), 0, dp(16), dp(12))
        })
        val dialogo = AlertDialog.Builder(this).setView(caixa).create()
        fun opcao(recurso: Int, rotulo: String, cor: Int, acao: () -> Unit) {
            val linha = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = tocavel(arredondado(Color.TRANSPARENT, 14), 14)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
                )
                setOnClickListener { dialogo.dismiss(); acao() }
            }
            linha.addView(ImageView(this).apply {
                setImageResource(recurso)
                setColorFilter(cor)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(9), dp(9), dp(9), dp(9))
                background = arredondado(ACENTO_FUNDO, 999)
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            })
            linha.addView(TextView(this).apply {
                text = rotulo
                estilo(15f, if (cor == VERMELHO) VERMELHO else TEXTO, 500)
                setPadding(dp(14), 0, 0, 0)
            })
            caixa.addView(linha)
        }
        opcao(R.drawable.ic_open, "Abrir", SUAVE) { abrirItem(item) }
        opcao(R.drawable.ic_share, "Compartilhar", SUAVE) { compartilharItem(item) }
        opcao(R.drawable.ic_convert, "Converter formato", AZUL_CLARO) { dialogoConverter(item) }
        opcao(R.drawable.ic_trash, "Apagar", VERMELHO) { confirmarApagar(item) }
        dialogo.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        )
        dialogo.show()
        estilizarDialogo(dialogo, manterCores = true)
        caixa.alpha = 0f
        caixa.translationY = dp(16).toFloat()
        caixa.animate().alpha(1f).translationY(0f).setDuration(220)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    // Apagar nunca direto: confirma antes, pra nao apagar sem querer.
    private fun confirmarApagar(item: ItemHistorico) {
        AlertDialog.Builder(this)
            .setTitle("Quer apagar mesmo?")
            .setMessage("\"" + item.nomeArquivo + "\" vai sair do histórico.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar") { _, _ ->
                Historico.remover(this, item)
                mostrarHistorico()
                avisoBreve("Apagado do histórico.")
            }
            .show().also { estilizarDialogo(it) }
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
        caixaPlayer.addOnLayoutChangeListener { _, esquerda, topo, direita, baixo,
                esquerdaAntiga, topoAntigo, direitaAntiga, baixoAntigo ->
            val mudou = (direita - esquerda) != (direitaAntiga - esquerdaAntiga) ||
                (baixo - topo) != (baixoAntigo - topoAntigo)
            if (mudou && caixaPlayerAtiva === caixaPlayer) {
                videoPlayer?.let { ajustarTextura(textura, it.videoWidth, it.videoHeight) }
            }
        }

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
            background = tocavel(arredondado(Color.TRANSPARENT, 999), 999)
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
            estilo(12f, TEXTO, 500)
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
            progressTintList = android.content.res.ColorStateList.valueOf(AZUL_CLARO)
            thumbTintList = android.content.res.ColorStateList.valueOf(AZUL_CLARO)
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
        // Video inteiro dentro da caixa, sem cortar nada e sem esticar:
        // a propria textura ganha o tamanho encaixado na proporcao do
        // video e fica centralizada (o resto e faixa preta). Antes era
        // uma matriz de escala calculada uma vez; ao girar para tela
        // cheia ela ficava com a medida velha e cortava a parte de baixo.
        if (larguraVideo <= 0 || alturaVideo <= 0) return
        val pai = textura.parent as? View ?: return
        val larguraCaixa = pai.width - pai.paddingLeft - pai.paddingRight
        val alturaCaixa = pai.height - pai.paddingTop - pai.paddingBottom
        if (larguraCaixa <= 0 || alturaCaixa <= 0) {
            textura.post { ajustarTextura(textura, larguraVideo, alturaVideo) }
            return
        }
        val escala = minOf(
            larguraCaixa.toFloat() / larguraVideo,
            alturaCaixa.toFloat() / alturaVideo
        )
        val novaLargura = (larguraVideo * escala).toInt().coerceAtLeast(1)
        val novaAltura = (alturaVideo * escala).toInt().coerceAtLeast(1)
        val params = textura.layoutParams as? FrameLayout.LayoutParams ?: return
        if (params.width != novaLargura || params.height != novaAltura ||
            params.gravity != Gravity.CENTER
        ) {
            params.width = novaLargura
            params.height = novaAltura
            params.gravity = Gravity.CENTER
            textura.layoutParams = params
        }
        textura.setTransform(android.graphics.Matrix())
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

    // ---------- Opcoes (qualidade, fila, trecho...) ----------

    private fun atualizarRotulosOpcoes() {
        if (!::btnQualidade.isInitialized) return
        val qualidades = listOf("Auto", "1080p", "720p", "480p", "360p")
        btnQualidade.text = "Qualidade\n" + qualidades[qualidadeIdx]
        btnLegenda.text = "Legenda\n" + if (baixarLegenda) "Sim" else "Não"
        btnPlaylist.text = "Playlist\n" + if (baixarPlaylist) "Sim" else "Não"
        btnTrecho.text = if (trechoInicio.isEmpty() && trechoFim.isEmpty()) "Trecho\ninteiro"
            else "Trecho\n" + trechoInicio.ifEmpty { "0" } + "-" + trechoFim.ifEmpty { "fim" }
        btnNome.text = if (nomePersonalizado.isEmpty()) "Renomear\noriginal" else "Renomear\ndefinido"
        btnFila.text = "Fila\n" + filaDownloads.size
        pintarChip(btnQualidade, qualidadeIdx != 0)
        pintarChip(btnLegenda, baixarLegenda)
        pintarChip(btnPlaylist, baixarPlaylist)
        pintarChip(btnTrecho, trechoInicio.isNotEmpty() || trechoFim.isNotEmpty())
        pintarChip(btnNome, nomePersonalizado.isNotEmpty())
        pintarChip(btnFila, filaDownloads.isNotEmpty())
    }

    private fun pintarChip(botao: Button, ativo: Boolean) {
        // Todos os botoes da mesma cor no tema (2.1): o ativo se
        // destaca pela borda e pelo texto, nao por outra cor de fundo.
        botao.background = tocavel(
            gradienteVertical(
                intArrayOf(CARTAO_ALTO, CARTAO), 16,
                if (ativo) TEXTO else BORDA_SUAVE
            ),
            16
        )
        botao.setTextColor(if (ativo) TEXTO else SUAVE)
    }

    private fun dialogoTrecho() {
        val caixa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val campoInicio = EditText(this).apply {
            hint = "Início (ex.: 0:30)"
            estilo(15f, TEXTO, 400)
            setHintTextColor(APAGADO)
            setText(trechoInicio)
            setSingleLine(true)
        }
        val campoFim = EditText(this).apply {
            hint = "Fim (ex.: 1:45)"
            estilo(15f, TEXTO, 400)
            setHintTextColor(APAGADO)
            setText(trechoFim)
            setSingleLine(true)
        }
        caixa.addView(campoInicio)
        caixa.addView(campoFim)
        AlertDialog.Builder(this)
            .setTitle("Cortar só um trecho")
            .setView(caixa)
            .setPositiveButton("Usar trecho") { _, _ ->
                trechoInicio = campoInicio.text.toString().trim()
                trechoFim = campoFim.text.toString().trim()
                atualizarRotulosOpcoes()
            }
            .setNeutralButton("Vídeo inteiro") { _, _ ->
                trechoInicio = ""
                trechoFim = ""
                atualizarRotulosOpcoes()
            }
            .setNegativeButton("Cancelar", null)
            .show().also { estilizarDialogo(it) }
    }

    private fun dialogoNome() {
        val campo = EditText(this).apply {
            hint = "Nome do arquivo (sem extensão)"
            estilo(15f, TEXTO, 400)
            setHintTextColor(APAGADO)
            setText(nomePersonalizado)
            setSingleLine(true)
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Renomear antes de baixar")
            .setView(campo)
            .setPositiveButton("Usar nome") { _, _ ->
                nomePersonalizado = campo.text.toString().trim()
                atualizarRotulosOpcoes()
            }
            .setNeutralButton("Nome original") { _, _ ->
                nomePersonalizado = ""
                atualizarRotulosOpcoes()
            }
            .setNegativeButton("Cancelar", null)
            .show().also { estilizarDialogo(it) }
    }

    private fun estaNoWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        return caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun podeBaixarNaRede(): Boolean {
        val soWifi = getSharedPreferences("baixar", Context.MODE_PRIVATE)
            .getBoolean("so_wifi", false)
        if (!soWifi) return true
        val noWifi = estaNoWifi()
        if (!noWifi) {
            mostrarEstado("Baixar só no Wi-Fi está ligado e você não está no Wi-Fi. Conecte ou desligue nas configurações (engrenagem).", erro = true)
        }
        return noWifi
    }

    // Fila agendada para o Wi-Fi, guardada no aparelho.
    private fun agendarLinks(urls: List<String>, audioOnly: Boolean) {
        val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
        val atuais = runCatching {
            JSONArray(prefs.getString("fila_agendada", "[]"))
        }.getOrDefault(JSONArray())
        urls.forEach { url ->
            atuais.put(JSONObject().put("url", url).put("audio", audioOnly))
        }
        prefs.edit().putString("fila_agendada", atuais.toString()).apply()
    }

    private fun totalAgendados(): Int = runCatching {
        JSONArray(
            getSharedPreferences("baixar", Context.MODE_PRIVATE)
                .getString("fila_agendada", "[]")
        ).length()
    }.getOrDefault(0)

    private fun verificarAgendados() {
        if (!estaNoWifi() || isDownloading) return
        val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
        val bruto = prefs.getString("fila_agendada", null) ?: return
        val lista = runCatching { JSONArray(bruto) }.getOrNull() ?: return
        if (lista.length() == 0) return
        prefs.edit().remove("fila_agendada").apply()
        for (i in 0 until lista.length()) {
            val item = lista.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (url.isNotBlank()) {
                filaDownloads.addLast(url to item.optBoolean("audio"))
            }
        }
        if (filaDownloads.isNotEmpty()) {
            avisoBreve("Wi-Fi voltou: baixando o que estava agendado.")
            processarFila()
        }
    }

    private fun observarRede() {
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    runOnUiThread { verificarAgendados() }
                }
            }
            redeCallback = callback
            cm.registerDefaultNetworkCallback(callback)
        }
    }

    private fun espacoLivreGb(): Double {
        val stat = StatFs(Environment.getDataDirectory().path)
        return stat.availableBytes / 1_000_000_000.0
    }

    private fun pedirPermissaoNotificacao() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }
    }

    private fun notificarConcluido(nomeArquivo: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "baixar_concluido", "Download concluído",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }
            val abrirApp = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notificacao = android.app.Notification.Builder(this, "baixar_concluido")
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle("Download concluído")
                .setContentText(nomeArquivo)
                .setContentIntent(abrirApp)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notificacao)
        }
    }


    // ---------- Atualizar o app por dentro (2.5) ----------
    // O build publica cada versao como release publica no GitHub.
    // O app olha a ultima release, avisa, baixa o APK e abre a
    // instalacao por cima (mesma assinatura). Vale da 2.5 em diante.
    private fun versaoAtual(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull() ?: "?"

    private fun versaoMaisNova(nova: String, atual: String): Boolean {
        fun partes(v: String) = v.trim().removePrefix("v")
            .split('.').map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val a = partes(nova); val b = partes(atual)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun verificarAtualizacaoApp(silencioso: Boolean) {
        val prefs = getSharedPreferences("baixar", Context.MODE_PRIVATE)
        if (silencioso) {
            val ultima = prefs.getLong("app_checado_em", 0L)
            if (System.currentTimeMillis() - ultima < 24 * 60 * 60 * 1000L) return
        } else {
            fecharPagina()
            mostrarEstado("Procurando versão nova do app...")
        }
        scope.launch {
            val achado = withContext(Dispatchers.IO) {
                runCatching {
                    val conexao = URL(
                        "https://api.github.com/repos/Cysarnujon/Baixar-/releases/latest"
                    ).openConnection() as HttpURLConnection
                    conexao.connectTimeout = 8000
                    conexao.readTimeout = 8000
                    conexao.setRequestProperty("Accept", "application/vnd.github+json")
                    if (conexao.responseCode != 200) return@runCatching null
                    val json = JSONObject(
                        conexao.inputStream.bufferedReader().use { it.readText() }
                    )
                    val tag = json.optString("tag_name")
                    val assets = json.optJSONArray("assets")
                    var apk: String? = null
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            if (asset.optString("name").endsWith(".apk", true)) {
                                apk = asset.optString("browser_download_url")
                                break
                            }
                        }
                    }
                    if (tag.isBlank() || apk.isNullOrBlank()) null else tag to apk!!
                }.getOrNull()
            }
            prefs.edit().putLong("app_checado_em", System.currentTimeMillis()).apply()
            if (achado == null) {
                if (!silencioso) {
                    mostrarEstado(
                        "Não achei versão nova publicada. Você está na " +
                            versaoAtual() + ".", erro = true
                    )
                }
                return@launch
            }
            val (tag, urlApk) = achado
            if (!versaoMaisNova(tag, versaoAtual())) {
                if (!silencioso) avisoBreve("O app já está na versão mais nova (" + versaoAtual() + ").")
                return@launch
            }
            if (silencioso && prefs.getString("app_avisado", "") == tag) return@launch
            prefs.edit().putString("app_avisado", tag).apply()
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Versão nova do Baixar")
                .setMessage(
                    "Saiu a " + tag.removePrefix("v") + " (você está na " +
                        versaoAtual() + "). Baixar e instalar por cima?"
                )
                .setPositiveButton("Baixar e instalar") { _, _ -> baixarAtualizacao(urlApk) }
                .setNegativeButton("Depois", null)
                .show().also { estilizarDialogo(it) }
        }
    }

    private fun baixarAtualizacao(urlApk: String) {
        mostrarEstado("Baixando a versão nova do app...")
        ServicoDownload.progresso(this, "Baixando a versão nova do app...", -1)
        scope.launch {
            try {
                val arquivo = withContext(Dispatchers.IO) {
                    val pasta = File(cacheDir, "atualizacao").apply { mkdirs() }
                    val destino = File(pasta, "baixar-novo.apk")
                    val conexao = URL(urlApk).openConnection() as HttpURLConnection
                    conexao.connectTimeout = 15000
                    conexao.readTimeout = 30000
                    conexao.instanceFollowRedirects = true
                    val total = conexao.contentLengthLong
                    conexao.inputStream.use { entrada ->
                        destino.outputStream().use { saida ->
                            val buffer = ByteArray(64 * 1024)
                            var lido = 0L
                            while (true) {
                                val n = entrada.read(buffer)
                                if (n < 0) break
                                saida.write(buffer, 0, n)
                                lido += n
                                if (total > 0) {
                                    val pct = (lido * 100 / total).toInt()
                                    if (pct != ultimaNotificacaoPct) {
                                        ultimaNotificacaoPct = pct
                                        runOnUiThread {
                                            progressBar.setProgress(pct, true)
                                            statusText.text =
                                                "Baixando a versão nova: $pct%"
                                        }
                                        ServicoDownload.progresso(
                                            this@MainActivity,
                                            "Baixando a versão nova: $pct%", pct
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (destino.length() < 1_000_000) {
                        throw IllegalStateException("APK baixado incompleto.")
                    }
                    destino
                }
                ServicoDownload.fim(this@MainActivity, "Versão nova baixada. Toque para instalar.")
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    this@MainActivity, "com.cysarnujon.baixar.fileprovider", arquivo
                )
                startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK
                    )
                })
                avisoBreve("Confirme a instalação por cima.")
            } catch (e: Exception) {
                ServicoDownload.fim(this@MainActivity, "Não foi possível baixar a atualização.")
                mostrarEstado("Não foi possível baixar a atualização. Tente de novo mais tarde.", erro = true)
            }
        }
    }

    private fun dialogoConverter(item: ItemHistorico) {
        val ehVideo = item.mimeType.startsWith("video")
        val formatos = if (ehVideo) arrayOf("MP3 (só o áudio)", "M4A (só o áudio)", "MP4")
            else arrayOf("MP3", "M4A", "WAV")
        AlertDialog.Builder(this)
            .setTitle("Converter para")
            .setItems(formatos) { _, qual ->
                val destino = when {
                    ehVideo && qual == 2 -> "mp4"
                    qual == 0 -> "mp3"
                    qual == 1 -> "m4a"
                    else -> "wav"
                }
                converterItem(item, destino)
            }
            .show().also { estilizarDialogo(it) }
    }

    private fun arquivoFfmpeg(): File? {
        val candidatos = mutableListOf<File>()
        candidatos.add(File(applicationInfo.nativeLibraryDir, "libffmpeg.so"))
        File(filesDir, "youtubedl-android/packages").walkTopDown().maxDepth(6)
            .filter { it.isFile && (it.name == "ffmpeg" || it.name == "libffmpeg.so") }
            .forEach { candidatos.add(it) }
        return candidatos.firstOrNull { it.exists() && it.length() > 0 }
    }

    private fun converterItem(item: ItemHistorico, formato: String) {
        val uri = uriDoItem(item)
        if (uri == null) {
            mostrarEstado("Arquivo ainda não achado em Downloads.")
            return
        }
        mostrarEstado("Convertendo para " + formato.uppercase() + "...")
        mostrarEtapa(1, "Convertendo para " + formato.uppercase(), reiniciar = true)
        scope.launch {
            try {
                val caminho = withContext(Dispatchers.IO) {
                    engineInitJob?.join()
                    val ffmpeg = arquivoFfmpeg()
                        ?: throw IllegalStateException("Motor de conversão não achado.")
                    val dir = File(cacheDir, "conv_" + System.currentTimeMillis())
                        .apply { mkdirs() }
                    try {
                        val entrada = File(dir, item.nomeArquivo)
                        contentResolver.openInputStream(uri)?.use { input ->
                            entrada.outputStream().use { input.copyTo(it) }
                        } ?: throw IllegalStateException("Não foi possível ler o arquivo.")
                        val base = item.nomeArquivo.substringBeforeLast('.')
                        val saida = File(dir, base + "." + formato)
                        val args = mutableListOf(ffmpeg.absolutePath, "-y", "-i", entrada.absolutePath)
                        when (formato) {
                            "mp3" -> args.addAll(
                                listOf("-vn", "-codec:a", "libmp3lame", "-q:a", "2")
                            )
                            "m4a" -> args.addAll(
                                listOf("-vn", "-codec:a", "aac", "-b:a", "192k")
                            )
                            "wav" -> args.addAll(listOf("-vn", "-codec:a", "pcm_s16le"))
                            else -> args.addAll(listOf("-codec", "copy"))
                        }
                        args.add(saida.absolutePath)
                        val processo = ProcessBuilder(args)
                            .redirectErrorStream(true).start()
                        processo.inputStream.bufferedReader().readText()
                        val codigo = processo.waitFor()
                        if (codigo != 0 || !saida.exists() || saida.length() == 0L) {
                            throw IllegalStateException("A conversão falhou (código " + codigo + ").")
                        }
                        val mime = when (formato) {
                            "mp3" -> "audio/mpeg"
                            "m4a" -> "audio/mp4"
                            "wav" -> "audio/wav"
                            else -> "video/mp4"
                        }
                        saveToDownloads(saida, formato != "mp4", mime)
                    } finally {
                        dir.deleteRecursively()
                    }
                }
                val nome = caminho.substringAfterLast('/')
                Historico.adicionar(
                    this@MainActivity,
                    ItemHistorico(
                        link = item.link,
                        nomeArquivo = nome,
                        dataMillis = System.currentTimeMillis(),
                        ondeSalvou = caminho,
                        uri = ultimaUriSalva,
                        mimeType = when (formato) {
                            "mp3" -> "audio/mpeg"
                            "m4a" -> "audio/mp4"
                            "wav" -> "audio/wav"
                            else -> "video/mp4"
                        }
                    )
                )
                avisoBreve("Convertido! Salvo em " + caminho.substringBeforeLast('/'))
                notificarConcluido(nome)
                mostrarHistorico()
            } catch (e: Exception) {
                mostrarEstado("Não foi possível converter: " + (e.message ?: "erro"))
            }
        }
    }
}
