package br.com.raevan.familialm.nucleo.assistente

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import br.com.raevan.familialm.R
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity
import br.com.raevan.familialm.dados.rede.ClienteSupabase
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.CacheConversaEv
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Serviço Mãos-Livres ("Ok Ev" / "Oi Ev" / "Ei Ev") em 1º plano que funciona
 * DENTRO e FORA DO APP (Home, outros apps e tela apagada) no Android 10–15.
 *
 * Por que usa AudioRecord direto + VAD adaptativo local em vez de SpeechRecognizer:
 * No Android 12–15, o SpeechRecognizer faz IPC para outro processo e perde acesso ao microfone
 * assim que o usuário minimiza o app ("fora do app"). Já o AudioRecord dentro deste próprio
 * ForegroundService (FOREGROUND_SERVICE_TYPE_MICROPHONE) mantém permissão contínua de microfone
 * em segundo plano, consumindo zero rede durante o silêncio.
 *
 * Além disso, caso o Android 14/15 bloqueie a abertura de janela visual em segundo plano
 * (quando o usuário ainda não ativou "Aparecer sobre outros apps"), o próprio serviço
 * escuta o comando seguinte por 9.5s após o "Plim-Plim ✨" e responde em voz alta
 * com a voz fofinha da Ev fora do app!
 */
class ServicoWakeWordEv : Service() {

    private val escopoServico = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var jobCapturaAudio: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var sintetizadorBackground: SintetizadorVozEv? = null

    @Volatile
    private var pausadoTemporariamente = false

    @Volatile
    private var destruido = false

    @Volatile
    private var evFalandoEmBackground = false

    @Volatile
    private var ultimoAcionamentoMs = 0L

    @Volatile
    private var ateQuandoAguardarComandoMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { ClienteSupabase.inicializar(applicationContext) }
        runCatching { GerenciadorSessao.inicializar(applicationContext) }
        runCatching { CacheConversaEv.inicializar(applicationContext) }
        PreferenciasAssistenteEv.inicializar(this)
        sintetizadorBackground = SintetizadorVozEv(applicationContext)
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
                ateQuandoAguardarComandoMs = 0L
                sintetizadorBackground?.parar()
                evFalandoEmBackground = false
                pararLoopAudioRecord()
                return START_STICKY
            }
            ACTION_RETOMAR_MICROFONE_OVERLAY -> {
                pausadoTemporariamente = false
                garantirLoopAudioRecordAtivo()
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
            adquirirWakeLockParcial()
            PreferenciasAssistenteEv.atualizarStatusServico(true)
            pausadoTemporariamente = PreferenciasAssistenteEv.obter(this).overlayAbertoAgora
            if (!pausadoTemporariamente) {
                garantirLoopAudioRecordAtivo()
            }
        } catch (_: Exception) {
            PreferenciasAssistenteEv.atualizarStatusServico(false)
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun adquirirWakeLockParcial() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(PowerManager::class.java) ?: return
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "FamiliaOS:EvWakeWordAudioLock"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun liberarWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
            wakeLock = null
        }
    }

    private fun garantirLoopAudioRecordAtivo() {
        if (destruido || pausadoTemporariamente) return
        if (jobCapturaAudio?.isActive == true) return

        jobCapturaAudio = escopoServico.launch {
            executarLoopVadAudioRecord()
        }
    }

    private fun pararLoopAudioRecord() {
        jobCapturaAudio?.cancel()
        jobCapturaAudio = null
    }

    @SuppressLint("MissingPermission")
    private suspend fun executarLoopVadAudioRecord() {
        val sampleRate = 16000
        val amostrasPorFrame = 320 // 20ms por frame a 16kHz
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(amostrasPorFrame * 10)

        while (escopoServico.isActive && !destruido && !pausadoTemporariamente) {
            var recorder: AudioRecord? = null
            try {
                recorder = criarAudioRecordRobusto(sampleRate, minBuf)
                if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                    delay(1200L)
                    continue
                }

                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    runCatching { recorder.release() }
                    delay(1200L)
                    continue
                }

                val frameBuffer = ShortArray(amostrasPorFrame)
                val preRollFrames = ArrayDeque<ShortArray>(26) // ~480ms de pre-roll
                val capturaAtual = ArrayList<ShortArray>(260)

                var pisoRuidoRms = 210.0
                var capturandoFala = false
                var framesVozAtiva = 0
                var framesSilencioPosFala = 0

                while (escopoServico.isActive && !destruido && !pausadoTemporariamente) {
                    val lidos = recorder.read(frameBuffer, 0, amostrasPorFrame)
                    if (lidos <= 0) {
                        delay(25L)
                        continue
                    }

                    // Anti-eco: ignora áudio enquanto a própria Ev está respondendo em segundo plano
                    if (evFalandoEmBackground) {
                        capturandoFala = false
                        capturaAtual.clear()
                        preRollFrames.clear()
                        framesVozAtiva = 0
                        framesSilencioPosFala = 0
                        continue
                    }

                    val agora = System.currentTimeMillis()
                    val modoComandoDireto = agora < ateQuandoAguardarComandoMs
                    val copiaFrame = if (lidos == amostrasPorFrame) {
                        frameBuffer.copyOf()
                    } else {
                        frameBuffer.copyOf(lidos)
                    }

                    val rms = calcularRms(copiaFrame)
                    val limiarInicio = max(350.0, pisoRuidoRms * 2.2)
                    val limiarContinuidade = max(250.0, pisoRuidoRms * 1.6)

                    if (!capturandoFala) {
                        if (rms >= limiarInicio) {
                            capturandoFala = true
                            framesVozAtiva = 1
                            framesSilencioPosFala = 0
                            capturaAtual.clear()
                            capturaAtual.addAll(preRollFrames)
                            capturaAtual.add(copiaFrame)
                            preRollFrames.clear()
                        } else {
                            // Atualiza suavemente o piso de ruído ambiente durante o silêncio (zero rede!)
                            pisoRuidoRms = (pisoRuidoRms * 0.97 + rms * 0.03).coerceIn(130.0, 1250.0)
                            if (preRollFrames.size >= 24) {
                                preRollFrames.removeFirst()
                            }
                            preRollFrames.addLast(copiaFrame)
                        }
                    } else {
                        capturaAtual.add(copiaFrame)
                        if (rms >= limiarContinuidade) {
                            framesVozAtiva++
                            framesSilencioPosFala = 0
                        } else {
                            framesSilencioPosFala++
                        }

                        val maxSilencioFrames = if (modoComandoDireto) 44 else 27 // 880ms cmd | 540ms wake-word
                        val maxTotalFrames = if (modoComandoDireto) 420 else 210  // 8.4s cmd | 4.2s wake-word

                        if (framesSilencioPosFala >= maxSilencioFrames || capturaAtual.size >= maxTotalFrames) {
                            val framesCapturados = ArrayList(capturaAtual)
                            val vozAtivaTotal = framesVozAtiva
                            capturandoFala = false
                            capturaAtual.clear()
                            framesVozAtiva = 0
                            framesSilencioPosFala = 0

                            // Filtra cliques/batidas curtas (< 240ms de voz humana)
                            if (vozAtivaTotal >= 12) {
                                val wavBytes = empacotarFramesEmWav16kHz(framesCapturados, sampleRate)
                                escopoServico.launch {
                                    analisarSegmentoCapturado(wavBytes, modoComandoDireto)
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                delay(1000L)
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun criarAudioRecordRobusto(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val fontes = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (fonte in fontes) {
            val rec = runCatching {
                AudioRecord(
                    fonte,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    private fun calcularRms(amostras: ShortArray): Double {
        if (amostras.isEmpty()) return 0.0
        var soma = 0.0
        for (s in amostras) {
            val v = s.toDouble()
            soma += v * v
        }
        return sqrt(soma / amostras.size)
    }

    private fun empacotarFramesEmWav16kHz(frames: List<ShortArray>, sampleRate: Int): ByteArray {
        val totalShorts = frames.sumOf { it.size }
        val pcmBytesLen = totalShorts * 2
        val out = ByteArrayOutputStream(44 + pcmBytesLen)

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmBytesLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // Subchunk1Size PCM
            putShort(1) // AudioFormat = 1 (PCM)
            putShort(1) // NumChannels = 1 (Mono)
            putInt(sampleRate)
            putInt(sampleRate * 2) // ByteRate
            putShort(2) // BlockAlign
            putShort(16) // BitsPerSample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmBytesLen)
        }
        out.write(header.array())

        val bufFrame = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in frames) {
            val bytesNecessarios = frame.size * 2
            val bb = if (bytesNecessarios <= bufFrame.capacity()) {
                bufFrame.clear()
                bufFrame
            } else {
                ByteBuffer.allocate(bytesNecessarios).order(ByteOrder.LITTLE_ENDIAN)
            }
            for (s in frame) {
                bb.putShort(s)
            }
            out.write(bb.array(), 0, bytesNecessarios)
        }
        return out.toByteArray()
    }

    private suspend fun analisarSegmentoCapturado(wavBytes: ByteArray, eraModoComandoDireto: Boolean) {
        if (destruido || pausadoTemporariamente) return
        val transcricao = ClienteMuseApi.transcreverBytesAudioPrivado(
            bytesAudio = wavBytes,
            nomeArquivo = "ev_wake.wav",
            mimeType = "audio/wav"
        )?.trim().orEmpty()

        if (transcricao.isBlank() || destruido || pausadoTemporariamente) return

        // Se já estávamos na janela pós-"Ok Ev" aguardando o pedido do usuário em 2º plano:
        if (eraModoComandoDireto || System.currentTimeMillis() < ateQuandoAguardarComandoMs) {
            ateQuandoAguardarComandoMs = 0L
            val analiseExtra = DetectorWakeWordLocal.analisar(transcricao)
            val pedidoLimpo = if (analiseExtra.detectado && analiseExtra.comandoDireto.isNotBlank()) {
                analiseExtra.comandoDireto
            } else if (analiseExtra.detectado) {
                // O usuário repetiu só "Ok Ev" — renova a janela de escuta e toca o Plim-Plim de novo!
                SintetizadorVozEv.tocarSinalAcionamentoOkEv()
                vibrarConfirmacaoCurta()
                ateQuandoAguardarComandoMs = System.currentTimeMillis() + 9500L
                return
            } else {
                transcricao
            }

            if (pedidoLimpo.isNotBlank()) {
                responderComandoEmSegundoPlano(pedidoLimpo)
            }
            return
        }

        // Modo normal: verifica se o usuário chamou "Ok Ev" / "Oi Ev" / "Ei Ev"
        val res = DetectorWakeWordLocal.analisar(transcricao)
        if (!res.detectado) return

        val agora = System.currentTimeMillis()
        if (agora - ultimoAcionamentoMs < 1800L) return
        ultimoAcionamentoMs = agora

        // 1. Feedback IMEDIATO: Som Fofinho "Plim-Plim ✨" + Vibração Dupla!
        SintetizadorVozEv.tocarSinalAcionamentoOkEv()
        vibrarConfirmacaoCurta()

        val podeSobreporApps = Settings.canDrawOverlays(this)
        val intentOverlay = Intent(this, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, "wake_word_background")
            if (res.comandoDireto.isNotBlank()) {
                putExtra(EvAssistActivity.EXTRA_COMANDO_INICIAL, res.comandoDireto)
            }
        }

        if (podeSobreporApps) {
            // Com SYSTEM_ALERT_WINDOW ativo, o Android 10–15 permite abrir EvAssistActivity sobre qualquer tela!
            pausadoTemporariamente = true
            pararLoopAudioRecord()
            runCatching { startActivity(intentOverlay) }
            dispararAlertaAcionamentoFullScreen(intentOverlay, res.comandoDireto)

            // Guardião de segurança: se por algum motivo a Activity não abriu em 750ms, reassume em 2º plano!
            delay(750L)
            if (!destruido && !PreferenciasAssistenteEv.obter(this).overlayAbertoAgora) {
                pausadoTemporariamente = false
                garantirLoopAudioRecordAtivo()
                atenderPorVozEmSegundoPlano(res.comandoDireto, intentOverlay)
            }
        } else {
            // Sem SYSTEM_ALERT_WINDOW fora do app: tenta abrir a Activity/FullScreenIntent
            // E garante atendimento 100% por voz em 2º plano caso o Android 14/15 bloqueie a janela!
            runCatching { startActivity(intentOverlay) }
            dispararAlertaAcionamentoFullScreen(intentOverlay, res.comandoDireto)
            delay(420L)
            if (!destruido && !PreferenciasAssistenteEv.obter(this).overlayAbertoAgora) {
                atenderPorVozEmSegundoPlano(res.comandoDireto, intentOverlay)
            }
        }
    }

    private suspend fun atenderPorVozEmSegundoPlano(comandoDireto: String, intentOverlay: Intent) {
        if (comandoDireto.isNotBlank()) {
            responderComandoEmSegundoPlano(comandoDireto)
        } else {
            // Abre janela de 9.5s ouvindo o pedido imediatamente após o Plim-Plim!
            ateQuandoAguardarComandoMs = System.currentTimeMillis() + 9500L
            atualizarNotificacaoStatusConversa(
                titulo = "🎙️ Ev está te ouvindo! Pode falar...",
                texto = "Fale seu pedido agora ou toque aqui para abrir o cartão da Ev",
                intentOverlay = intentOverlay
            )
        }
    }

    private suspend fun responderComandoEmSegundoPlano(pergunta: String) {
        val limpa = pergunta.trim()
        if (limpa.isBlank() || destruido) return

        val intentOverlay = Intent(this, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        atualizarNotificacaoStatusConversa(
            titulo = "✨ Ev pensando...",
            texto = "\"$limpa\"",
            intentOverlay = intentOverlay
        )

        val gs = runCatching { GerenciadorSessao.obterInstancia() }.getOrNull()
        val familiaId = gs?.obterFamiliaIdAtiva()?.ifBlank { GerenciadorSessao.DEFAULT_FAMILIA_ID }
            ?: GerenciadorSessao.DEFAULT_FAMILIA_ID
        val uid = gs?.obterUsuarioIdAtivo()?.takeIf { it.isNotBlank() }
        val unome = gs?.obterUsuarioNomeAtivo()?.takeIf { it.isNotBlank() } ?: "Família"
        val uperfil = gs?.obterUsuarioPerfilAtivo()?.takeIf { it.isNotBlank() } ?: "pai_admin"

        runCatching {
            CacheConversaEv.adicionarMensagem(
                familiaId = familiaId,
                escopo = EscopoMuse.FAMILIA,
                usuarioId = uid,
                mensagem = MensagemMuse(
                    id = "u-${System.currentTimeMillis()}",
                    escopo = EscopoMuse.FAMILIA.valorApi,
                    superficie = "ok_ev_segundo_plano",
                    papel = "user",
                    conteudo = limpa
                )
            )
        }

        val prefs = PreferenciasAssistenteEv.obter(this)
        val resp = ClienteMuseApi.conversarComMuse(
            mensagem = limpa,
            familiaId = familiaId,
            usuarioId = uid,
            usuarioNome = unome,
            usuarioPerfil = uperfil,
            escopo = EscopoMuse.FAMILIA,
            superficie = "assistente_android_voz",
            incluirAudioTts = prefs.responderPorVoz,
            vozId = prefs.vozEvId
        )

        runCatching {
            CacheConversaEv.adicionarMensagem(
                familiaId = familiaId,
                escopo = EscopoMuse.FAMILIA,
                usuarioId = uid,
                mensagem = MensagemMuse(
                    id = "a-${System.currentTimeMillis()}",
                    escopo = EscopoMuse.FAMILIA.valorApi,
                    superficie = "ok_ev_segundo_plano",
                    papel = "assistant",
                    conteudo = resp.resposta,
                    provedorIa = resp.provedorIa,
                    piiMascarado = resp.piiMascarado
                )
            )
        }

        val resumoNotif = if (resp.resposta.length > 140) resp.resposta.take(140) + "..." else resp.resposta
        atualizarNotificacaoStatusConversa(
            titulo = "🌸 Ev respondeu:",
            texto = resumoNotif,
            intentOverlay = intentOverlay,
            timeoutMs = 12000L
        )

        if (prefs.responderPorVoz && resp.resposta.isNotBlank()) {
            evFalandoEmBackground = true
            sintetizadorBackground?.falar(
                texto = resp.resposta,
                vozId = prefs.vozEvId,
                audioPrimeiraFraseB64 = resp.audioPrimeiraFraseB64,
                textoRestanteOverride = resp.textoRestanteTts,
                liberarMusicaAoTerminar = true,
                aoIniciar = { evFalandoEmBackground = true },
                aoConcluir = { evFalandoEmBackground = false }
            )
        }
    }

    private fun dispararAlertaAcionamentoFullScreen(intentOverlay: Intent, comandoDireto: String) {
        val texto = if (comandoDireto.isNotBlank()) {
            "Processando: \"$comandoDireto\""
        } else {
            "Pode falar seu pedido agora! (Toque para abrir a janela da Ev)"
        }
        atualizarNotificacaoStatusConversa(
            titulo = "✨ Ev está te ouvindo!",
            texto = texto,
            intentOverlay = intentOverlay,
            usarFullScreen = true,
            timeoutMs = 9500L
        )
    }

    private fun atualizarNotificacaoStatusConversa(
        titulo: String,
        texto: String,
        intentOverlay: Intent,
        usarFullScreen: Boolean = false,
        timeoutMs: Long = 9500L
    ) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val piOverlay = PendingIntent.getActivity(
                this,
                4299,
                intentOverlay,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(this, CANAL_ACIONAMENTO_ID)
                .setSmallIcon(R.drawable.ic_ev_mic_tile)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setContentIntent(piOverlay)
                .setAutoCancel(true)
                .setTimeoutAfter(timeoutMs)

            if (usarFullScreen) {
                builder.setFullScreenIntent(piOverlay, true)
            }
            nm.notify(NOTIF_ACIONAMENTO_ID, builder.build())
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
            description = "Mantém a Ev pronta para responder ao comando de voz 'Ok Ev' dentro e fora do app."
            setShowBadge(false)
        }
        val canalAcionamento = NotificationChannel(
            CANAL_ACIONAMENTO_ID,
            "Ev • Acionamento Instantâneo por Voz",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Exibe e responde imediatamente ao ouvir 'Ok Ev' fora do app."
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
            .setContentTitle("✨ Ev pronta fora do app • Diga \"Ok Ev\"")
            .setContentText("Escuta mãos-livres ativa em 2º plano • Toque para falar")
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
        ateQuandoAguardarComandoMs = 0L
        pararLoopAudioRecord()
        sintetizadorBackground?.encerrar()
        sintetizadorBackground = null
        liberarWakeLock()
        PreferenciasAssistenteEv.atualizarStatusServico(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        destruido = true
        ateQuandoAguardarComandoMs = 0L
        pararLoopAudioRecord()
        sintetizadorBackground?.encerrar()
        sintetizadorBackground = null
        liberarWakeLock()
        escopoServico.cancel()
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
