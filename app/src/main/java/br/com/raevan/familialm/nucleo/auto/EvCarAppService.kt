package br.com.raevan.familialm.nucleo.auto

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import br.com.raevan.familialm.R
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.CacheConversaEv
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import br.com.raevan.familialm.nucleo.assistente.PreferenciasAssistenteEv
import br.com.raevan.familialm.nucleo.assistente.SintetizadorVozEv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Serviço Oficial do Android Auto para conversar com a Ev Soberana mãos-livres no carro.
 * Pausa a música automaticamente durante a conversa e a retoma assim que a Ev termina de falar!
 */
class EvCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session {
        return EvCarSession()
    }
}

class EvCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        return TelaEvAndroidAuto(carContext)
    }
}

class TelaEvAndroidAuto(carContext: CarContext) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sintetizador = SintetizadorVozEv(carContext.applicationContext)
    private var jobVoz: Job? = null

    private var ouvindoAgora = false
    private var processandoAgora = false
    private var falandoAgora = false
    private var ultimaPergunta: String = "Toque em '🎙️ Falar' para conversar no carro"
    private var ultimaResposta: String = "A música pausa enquanto conversamos e volta automaticamente ao terminar."

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                jobVoz?.cancel()
                sintetizador.encerrar()
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val iconeEv = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_ev_mic_tile)
        ).setTint(CarColor.GREEN).build()

        val statusCabecalho = when {
            ouvindoAgora -> "🎙️ Ouvindo você no carro... Pode falar!"
            processandoAgora -> "⚡ Ev pensando..."
            falandoAgora -> "🌸 Ev falando nos alto-falantes..."
            else -> "✨ Ev Soberana • Pronta no Android Auto"
        }

        val actionStripBuilder = ActionStrip.Builder()
        if (falandoAgora || ouvindoAgora) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("⏹ Parar")
                    .setOnClickListener { interromperEVoltarMusica() }
                    .build()
            )
        } else {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("🎙️ Falar")
                    .setIcon(iconeEv)
                    .setOnClickListener { iniciarCapturaVozCarro() }
                    .build()
            )
        }

        val lista = ItemList.Builder()

        lista.addItem(
            Row.Builder()
                .setTitle(statusCabecalho)
                .addText(ultimaPergunta.take(90))
                .addText(ultimaResposta.replace("\n", " ").take(140))
                .setImage(iconeEv)
                .setOnClickListener {
                    if (falandoAgora || ouvindoAgora) {
                        interromperEVoltarMusica()
                    } else {
                        iniciarCapturaVozCarro()
                    }
                }
                .build()
        )

        lista.addItem(
            Row.Builder()
                .setTitle("🎙️ Conversar por Voz Livre")
                .addText("Pausa a música, ouve você e retoma ao final")
                .setOnClickListener { iniciarCapturaVozCarro() }
                .build()
        )

        lista.addItem(
            Row.Builder()
                .setTitle("🏠 Status da Casa Conectada")
                .addText("Luzes, ar-condicionado e sensores")
                .setOnClickListener {
                    enviarComandoCarro("Me dê um resumo rápido de 2 frases de como está a casa agora.")
                }
                .build()
        )

        lista.addItem(
            Row.Builder()
                .setTitle("📅 Minha Agenda de Hoje")
                .addText("Ouvir compromissos do dia")
                .setOnClickListener {
                    enviarComandoCarro("Quais são os meus compromissos de hoje na agenda? Responda de forma curta.")
                }
                .build()
        )

        lista.addItem(
            Row.Builder()
                .setTitle("💰 Resumo Financeiro & Contas")
                .addText("Saldo Pluggy e contas pendentes do mês")
                .setOnClickListener {
                    enviarComandoCarro("Como estão nossas finanças deste mês e quanto temos a pagar?")
                }
                .build()
        )

        lista.addItem(
            Row.Builder()
                .setTitle("📧 E-mails Importantes")
                .addText("Resumo rápido dos últimos e-mails")
                .setOnClickListener {
                    enviarComandoCarro("Tem algum e-mail importante ou boleto recente na minha caixa de entrada?")
                }
                .build()
        )

        return ListTemplate.Builder()
            .setTitle("Familia OS • Ev Auto")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStripBuilder.build())
            .setSingleList(lista.build())
            .build()
    }

    private fun interromperEVoltarMusica() {
        jobVoz?.cancel()
        ouvindoAgora = false
        processandoAgora = false
        falandoAgora = false
        sintetizador.parar(manterFocoAudio = false)
        invalidate()
    }

    @SuppressLint("MissingPermission")
    private fun iniciarCapturaVozCarro() {
        val temPermissaoMic = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!temPermissaoMic) {
            carContext.requestPermissions(listOf(Manifest.permission.RECORD_AUDIO)) { granted, _ ->
                if (granted.contains(Manifest.permission.RECORD_AUDIO)) {
                    iniciarCapturaVozCarro()
                } else {
                    CarToast.makeText(
                        carContext,
                        "Permita o microfone no app Familia OS para falar com a Ev.",
                        CarToast.LENGTH_LONG
                    ).show()
                }
            }
            return
        }

        jobVoz?.cancel()
        sintetizador.parar(manterFocoAudio = true)
        sintetizador.solicitarFocoParaConversa()
        SintetizadorVozEv.tocarSinalAcionamentoOkEv()

        ouvindoAgora = true
        processandoAgora = false
        falandoAgora = false
        ultimaPergunta = "Fale agora com a Ev..."
        invalidate()

        jobVoz = scope.launch {
            val wavFile = withContext(Dispatchers.IO) { capturarWavRapidoCarro() }
            ouvindoAgora = false

            if (wavFile == null) {
                sintetizador.liberarFocoParaRetomarMusica()
                ultimaPergunta = "Não ouvi nenhuma fala."
                ultimaResposta = "Música retomada automaticamente. Toque em '🎙️ Falar' quando quiser."
                invalidate()
                return@launch
            }

            processandoAgora = true
            ultimaPergunta = "Transcrevendo sua fala..."
            invalidate()

            val textoTranscrito = ClienteMuseApi.transcreverAudioPrivado(wavFile, "audio/wav")
            runCatching { wavFile.delete() }

            if (textoTranscrito.isNullOrBlank()) {
                processandoAgora = false
                sintetizador.liberarFocoParaRetomarMusica()
                ultimaPergunta = "Não consegui entender o áudio."
                ultimaResposta = "Música retomada. Toque novamente para falar."
                invalidate()
                return@launch
            }

            enviarComandoCarro(textoTranscrito)
        }
    }

    private fun enviarComandoCarro(pergunta: String) {
        val limpa = pergunta.trim()
        if (limpa.isBlank()) return

        jobVoz?.cancel()
        sintetizador.parar(manterFocoAudio = true)
        sintetizador.solicitarFocoParaConversa()

        ouvindoAgora = false
        processandoAgora = true
        falandoAgora = false
        ultimaPergunta = "Você: $limpa"
        ultimaResposta = "Consultando a Ev..."
        invalidate()

        jobVoz = scope.launch {
            val prefs = PreferenciasAssistenteEv.obter(carContext.applicationContext)
            val gs = runCatching { GerenciadorSessao.obterInstancia() }.getOrNull()
            val familiaId = gs?.obterFamiliaIdAtiva()?.ifBlank { GerenciadorSessao.DEFAULT_FAMILIA_ID }
                ?: GerenciadorSessao.DEFAULT_FAMILIA_ID
            val uid = gs?.obterUsuarioIdAtivo()
            val unome = gs?.obterUsuarioNomeAtivo()?.ifBlank { "Motorista" } ?: "Motorista"
            val uperfil = gs?.obterUsuarioPerfilAtivo()?.ifBlank { "pai_admin" } ?: "pai_admin"

            val resp = ClienteMuseApi.conversarComMuse(
                mensagem = limpa,
                familiaId = familiaId,
                usuarioId = uid,
                usuarioNome = unome,
                usuarioPerfil = uperfil,
                escopo = EscopoMuse.FAMILIA,
                superficie = "android_auto_voz",
                incluirAudioTts = true,
                vozId = prefs.vozEvId
            )

            processandoAgora = false
            ultimaResposta = resp.resposta

            runCatching {
                CacheConversaEv.adicionarMensagem(
                    familiaId = familiaId,
                    escopo = EscopoMuse.FAMILIA,
                    usuarioId = uid,
                    mensagem = MensagemMuse(
                        id = "aa-u-${System.currentTimeMillis()}",
                        escopo = EscopoMuse.FAMILIA.valorApi,
                        superficie = "android_auto_voz",
                        papel = "user",
                        conteudo = limpa
                    )
                )
                CacheConversaEv.adicionarMensagem(
                    familiaId = familiaId,
                    escopo = EscopoMuse.FAMILIA,
                    usuarioId = uid,
                    mensagem = MensagemMuse(
                        id = "aa-a-${System.currentTimeMillis()}",
                        escopo = EscopoMuse.FAMILIA.valorApi,
                        superficie = "android_auto_voz",
                        papel = "assistant",
                        conteudo = resp.resposta,
                        provedorIa = resp.provedorIa
                    )
                )
            }

            falandoAgora = true
            invalidate()

            sintetizador.falar(
                texto = resp.resposta,
                vozId = prefs.vozEvId,
                audioPrimeiraFraseB64 = resp.audioPrimeiraFraseB64,
                textoRestanteOverride = resp.textoRestanteTts,
                liberarMusicaAoTerminar = true,
                aoIniciar = {
                    falandoAgora = true
                    invalidate()
                },
                aoConcluir = {
                    falandoAgora = false
                    sintetizador.liberarFocoParaRetomarMusica()
                    invalidate()
                }
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun capturarWavRapidoCarro(): File? {
        val sampleRate = 16000
        val frameSamples = 320
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 4)

        var recorder: AudioRecord? = null
        return try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return null
            recorder.startRecording()

            val buf = ShortArray(frameSamples)
            val preRoll = ArrayDeque<ShortArray>(20)
            val capturados = ArrayList<ShortArray>(400)
            var pisoRms = 240.0
            var detectouVoz = false
            var framesVoz = 0
            var framesSilencio = 0
            val inicio = System.currentTimeMillis()

            while (kotlin.coroutines.coroutineContext.isActive) {
                val n = recorder.read(buf, 0, frameSamples)
                if (n <= 0) {
                    delay(20L)
                    continue
                }
                val copia = if (n == frameSamples) buf.copyOf() else buf.copyOf(n)
                var soma = 0.0
                for (s in copia) {
                    val v = s.toDouble()
                    soma += v * v
                }
                val rms = sqrt(soma / copia.size)
                val limiarInicio = max(380.0, pisoRms * 2.15)
                val limiarCont = max(260.0, pisoRms * 1.5)

                if (!detectouVoz) {
                    if (rms >= limiarInicio) {
                        detectouVoz = true
                        framesVoz = 1
                        framesSilencio = 0
                        capturados.addAll(preRoll)
                        capturados.add(copia)
                        preRoll.clear()
                    } else {
                        pisoRms = (pisoRms * 0.96 + rms * 0.04).coerceIn(150.0, 1400.0)
                        if (preRoll.size >= 18) preRoll.removeFirst()
                        preRoll.addLast(copia)
                        if (System.currentTimeMillis() - inicio >= 5500L) break
                    }
                } else {
                    capturados.add(copia)
                    if (rms >= limiarCont) {
                        framesVoz++
                        framesSilencio = 0
                    } else {
                        framesSilencio++
                    }
                    if (framesSilencio >= 28 || capturados.size >= 400) break
                }
            }

            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            recorder = null

            if (!detectouVoz || framesVoz < 7) return null

            val totalSamples = capturados.sumOf { it.size }
            val pcmBytes = ByteBuffer.allocate(totalSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (c in capturados) {
                for (s in c) pcmBytes.putShort(s)
            }
            val pcm = pcmBytes.array()
            val wavOut = ByteArrayOutputStream(44 + pcm.size)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + pcm.size)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(sampleRate)
                putInt(sampleRate * 2)
                putShort(2)
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcm.size)
            }.array()
            wavOut.write(header)
            wavOut.write(pcm)

            val tempFile = File(carContext.cacheDir, "ev_auto_${System.currentTimeMillis()}.wav")
            tempFile.writeBytes(wavOut.toByteArray())
            tempFile
        } catch (_: Exception) {
            null
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }
}
