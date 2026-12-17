package br.com.raevan.familialm.nucleo.assistente

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import br.com.raevan.familialm.R
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity

/**
 * Serviço Mãos-Livres ("Ei Ev" / "Oi Ev" / "Ok Ev") em 1º plano com escuta local (on-device).
 * Libera o microfone imediatamente quando o EvAssistActivity sobe na tela e retoma ao fechar.
 */
class ServicoWakeWordEv : Service() {

    private val handlerPrincipal = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var escutandoCiclo = false
    private var pausadoTemporariamente = false
    private var destruido = false
    private var ultimoAcionamentoMs = 0L
    private var ultimoParcialDetectado: String? = null

    private val runnableReiniciarEscuta = Runnable {
        iniciarCicloEscutaLocal()
    }

    private val runnableDispararParcial = Runnable {
        val parcial = ultimoParcialDetectado
        if (!parcial.isNullOrBlank() && !pausadoTemporariamente && !destruido) {
            ultimoParcialDetectado = null
            processarCandidatos(listOf(parcial), parcial = true)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        PreferenciasAssistenteEv.inicializar(this)
        criarCanalNotificacao()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PARAR_WAKE_WORD -> {
                PreferenciasAssistenteEv.definirWakeWordManual(this, false)
                pararServicoLimpo()
                return START_NOT_STICKY
            }
            ACTION_PAUSAR_MICROFONE_OVERLAY -> {
                pausadoTemporariamente = true
                pararCicloAtual()
                return START_STICKY
            }
            ACTION_RETOMAR_MICROFONE_OVERLAY -> {
                pausadoTemporariamente = false
                agendarProximoCiclo(550L)
                return START_STICKY
            }
        }

        val temPermissaoMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!temPermissaoMic) {
            PreferenciasAssistenteEv.atualizarStatusServico(false)
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notificacao = construirNotificacao()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    notificacao,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIF_ID, notificacao)
            }
            PreferenciasAssistenteEv.atualizarStatusServico(true)
            pausadoTemporariamente = PreferenciasAssistenteEv.obter(this).overlayAbertoAgora
            if (!pausadoTemporariamente) {
                agendarProximoCiclo(250L)
            }
        } catch (_: Exception) {
            PreferenciasAssistenteEv.atualizarStatusServico(false)
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun iniciarCicloEscutaLocal() {
        if (destruido || pausadoTemporariamente || escutandoCiclo) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return

        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(listenerReconhecimento)
                }
            }
            val intentRec = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            ultimoParcialDetectado = null
            escutandoCiclo = true
            recognizer?.startListening(intentRec)
        } catch (_: Exception) {
            escutandoCiclo = false
            recriarRecognizerEAgendar(1500L)
        }
    }

    private fun pararCicloAtual() {
        handlerPrincipal.removeCallbacks(runnableReiniciarEscuta)
        handlerPrincipal.removeCallbacks(runnableDispararParcial)
        ultimoParcialDetectado = null
        escutandoCiclo = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun recriarRecognizerEAgendar(atrasoMs: Long) {
        pararCicloAtual()
        agendarProximoCiclo(atrasoMs)
    }

    private fun agendarProximoCiclo(atrasoMs: Long) {
        if (destruido || pausadoTemporariamente) return
        handlerPrincipal.removeCallbacks(runnableReiniciarEscuta)
        handlerPrincipal.postDelayed(runnableReiniciarEscuta, atrasoMs)
    }

    private val listenerReconhecimento = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            escutandoCiclo = false
        }

        override fun onError(error: Int) {
            escutandoCiclo = false
            handlerPrincipal.removeCallbacks(runnableDispararParcial)
            val parcialPendente = ultimoParcialDetectado
            ultimoParcialDetectado = null
            if (!parcialPendente.isNullOrBlank()) {
                if (processarCandidatos(listOf(parcialPendente), parcial = true)) {
                    return
                }
            }
            if (destruido || pausadoTemporariamente) return
            val atraso = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 280L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1400L
                else -> 950L
            }
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                recriarRecognizerEAgendar(atraso)
            } else {
                agendarProximoCiclo(atraso)
            }
        }

        override fun onResults(results: Bundle?) {
            escutandoCiclo = false
            handlerPrincipal.removeCallbacks(runnableDispararParcial)
            val parcialSalvo = ultimoParcialDetectado
            ultimoParcialDetectado = null
            val candidatos = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().toMutableList()
            if (!parcialSalvo.isNullOrBlank()) {
                candidatos.add(parcialSalvo)
            }
            if (!processarCandidatos(candidatos, parcial = false)) {
                agendarProximoCiclo(250L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val candidatos = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            for (texto in candidatos) {
                val analise = DetectorWakeWordLocal.analisar(texto)
                if (analise.detectado) {
                    ultimoParcialDetectado = texto
                    handlerPrincipal.removeCallbacks(runnableDispararParcial)
                    // Se o usuário falou só "Ok Ev" / "Oi Ev" e pausou, aciona rápido em 680ms com Plim-Plim!
                    // Se ele continuar falando o comando na mesma frase, o timer se renova até concluir.
                    val esperaMs = if (analise.comandoDireto.isBlank()) 680L else 1150L
                    handlerPrincipal.postDelayed(runnableDispararParcial, esperaMs)
                    return
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun processarCandidatos(candidatos: List<String>, parcial: Boolean): Boolean {
        val agora = System.currentTimeMillis()
        if (agora - ultimoAcionamentoMs < 2000L) return false

        for (frase in candidatos) {
            val res = DetectorWakeWordLocal.analisar(frase)
            if (res.detectado) {
                ultimoAcionamentoMs = agora
                pausadoTemporariamente = true
                pararCicloAtual()

                // Retorno IMEDIATO ao usuário: Som Fofinho "Plim-Plim ✨" + Vibração Dupla!
                SintetizadorVozEv.tocarSinalAcionamentoOkEv()
                vibrarConfirmacaoCurta()

                val intentOverlay = Intent(this, EvAssistActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, if (parcial) "wake_word_parcial" else "wake_word")
                    if (res.comandoDireto.isNotBlank()) {
                        putExtra(EvAssistActivity.EXTRA_COMANDO_INICIAL, res.comandoDireto)
                    }
                }
                runCatching { startActivity(intentOverlay) }
                dispararAlertaAcionamentoFullScreen(intentOverlay, res.comandoDireto)
                return true
            }
        }
        return false
    }

    private fun dispararAlertaAcionamentoFullScreen(intentOverlay: Intent, comandoDireto: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val piOverlay = PendingIntent.getActivity(
                this,
                4299,
                intentOverlay,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(this, CANAL_ACIONAMENTO_ID)
                .setSmallIcon(R.drawable.ic_ev_mic_tile)
                .setContentTitle("✨ Ev está te ouvindo!")
                .setContentText(
                    if (comandoDireto.isNotBlank()) "Processando: \"$comandoDireto\""
                    else "Toque aqui caso a janela da Ev não tenha subido automaticamente"
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(piOverlay, true)
                .setContentIntent(piOverlay)
                .setAutoCancel(true)
                .setTimeoutAfter(4500L)
                .build()
            nm.notify(NOTIF_ACIONAMENTO_ID, notif)
        }
    }

    private fun vibrarConfirmacaoCurta() {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 65L, 45L, 95L), -1))
        }
    }

    private fun criarCanalNotificacao() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val canal = NotificationChannel(
            CANAL_ID,
            "Ev • Escuta Mãos-Livres ('Ok Ev' / 'Oi Ev')",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantém a Ev pronta para responder ao comando de voz 'Ok Ev' ou 'Oi Ev'."
            setShowBadge(false)
        }
        val canalAcionamento = NotificationChannel(
            CANAL_ACIONAMENTO_ID,
            "Ev • Acionamento Instantâneo por Voz",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Exibe a Ev imediatamente na tela ao ouvir 'Ok Ev'."
            enableVibration(true)
            setSound(null, null)
        }
        nm.createNotificationChannel(canal)
        nm.createNotificationChannel(canalAcionamento)
    }

    private fun construirNotificacao(): Notification {
        val intentFalar = Intent(this, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, "notificacao_ev")
        }
        val piFalar = PendingIntent.getActivity(
            this,
            4201,
            intentFalar,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val intentParar = Intent(this, ServicoWakeWordEv::class.java).apply {
            action = ACTION_PARAR_WAKE_WORD
        }
        val piParar = PendingIntent.getService(
            this,
            4202,
            intentParar,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CANAL_ID)
            .setSmallIcon(R.drawable.ic_ev_mic_tile)
            .setContentTitle("✨ Ev está pronta • Diga \"Oi Ev\"")
            .setContentText("Escuta local privada ativa • Toque para falar agora")
            .setContentIntent(piFalar)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "🎙️ Falar Agora", piFalar)
            .addAction(0, "⏹️ Desativar", piParar)
            .build()
    }

    private fun pararServicoLimpo() {
        destruido = true
        pararCicloAtual()
        PreferenciasAssistenteEv.atualizarStatusServico(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        destruido = true
        pararCicloAtual()
        PreferenciasAssistenteEv.atualizarStatusServico(false)
        super.onDestroy()
    }

    companion object {
        private const val CANAL_ID = "ev_wake_word_handsfree_channel"
        private const val CANAL_ACIONAMENTO_ID = "ev_wake_word_trigger_high_channel"
        private const val NOTIF_ID = 4210
        private const val NOTIF_ACIONAMENTO_ID = 4211

        const val ACTION_INICIAR_WAKE_WORD = "br.com.raevan.familialm.ACTION_INICIAR_WAKE_WORD"
        const val ACTION_PARAR_WAKE_WORD = "br.com.raevan.familialm.ACTION_PARAR_WAKE_WORD"
        const val ACTION_PAUSAR_MICROFONE_OVERLAY = "br.com.raevan.familialm.ACTION_PAUSAR_MICROFONE_OVERLAY"
        const val ACTION_RETOMAR_MICROFONE_OVERLAY = "br.com.raevan.familialm.ACTION_RETOMAR_MICROFONE_OVERLAY"

        fun iniciar(context: Context): Boolean {
            val okMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!okMic) return false

            val intent = Intent(context, ServicoWakeWordEv::class.java).apply {
                action = ACTION_INICIAR_WAKE_WORD
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun parar(context: Context) {
            runCatching {
                context.stopService(Intent(context, ServicoWakeWordEv::class.java))
            }
            PreferenciasAssistenteEv.atualizarStatusServico(false)
        }

        fun notificarOverlayVisivel(context: Context, visivel: Boolean) {
            PreferenciasAssistenteEv.atualizarStatusOverlay(visivel)
            if (!PreferenciasAssistenteEv.obter(context).servicoEscutaRodando) return
            val intent = Intent(context, ServicoWakeWordEv::class.java).apply {
                action = if (visivel) ACTION_PAUSAR_MICROFONE_OVERLAY else ACTION_RETOMAR_MICROFONE_OVERLAY
            }
            runCatching { context.startService(intent) }
        }
    }
}
