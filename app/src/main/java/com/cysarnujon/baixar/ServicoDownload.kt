package com.cysarnujon.baixar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Segundo plano de verdade (2.5): enquanto o motor baixa, este servico
 * em primeiro plano segura o processo vivo mesmo com o app minimizado
 * e mostra o progresso na notificacao. Sem botao de pausar, como ele
 * pediu: so progresso, concluido ou erro. Tocar abre o app.
 */
class ServicoDownload : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        criarCanal()
        when (intent?.action) {
            ACAO_PROGRESSO -> {
                val texto = intent.getStringExtra(EXTRA_TEXTO) ?: "Baixando..."
                val pct = intent.getIntExtra(EXTRA_PCT, -1)
                startForeground(ID_PROGRESSO, notificacao(texto, pct, true))
            }
            ACAO_FIM -> {
                val texto = intent.getStringExtra(EXTRA_TEXTO) ?: "Download concluído"
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(ID_FIM, notificacao(texto, -1, false))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun criarCanal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CANAL, "Progresso do download", NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun notificacao(texto: String, pct: Int, emAndamento: Boolean): Notification {
        val abrir = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationCompat.Builder(this, CANAL)
        } else {
            @Suppress("DEPRECATION")
            NotificationCompat.Builder(this)
        }
        builder
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Baixar")
            .setContentText(texto)
            .setContentIntent(abrir)
            .setOnlyAlertOnce(true)
            .setOngoing(emAndamento)
            .setAutoCancel(!emAndamento)
        if (emAndamento) {
            if (pct in 0..100) builder.setProgress(100, pct, false)
            else builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    companion object {
        private const val CANAL = "baixar_progresso"
        private const val ID_PROGRESSO = 2501
        private const val ID_FIM = 2502
        private const val ACAO_PROGRESSO = "com.cysarnujon.baixar.PROGRESSO"
        private const val ACAO_FIM = "com.cysarnujon.baixar.FIM"
        private const val EXTRA_TEXTO = "texto"
        private const val EXTRA_PCT = "pct"

        @Volatile private var rodando = false

        private fun enviar(context: Context, acao: String, texto: String, pct: Int) {
            runCatching {
                val intent = Intent(context, ServicoDownload::class.java).apply {
                    action = acao
                    putExtra(EXTRA_TEXTO, texto)
                    putExtra(EXTRA_PCT, pct)
                }
                // Ja rodando em primeiro plano: startService comum
                // entrega o progresso mesmo com o app minimizado.
                if (rodando || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    context.startService(intent)
                } else {
                    context.startForegroundService(intent)
                }
                rodando = acao == ACAO_PROGRESSO
            }
        }

        fun progresso(context: Context, texto: String, pct: Int) =
            enviar(context, ACAO_PROGRESSO, texto, pct)

        fun fim(context: Context, texto: String) =
            enviar(context, ACAO_FIM, texto, -1)
    }
}
