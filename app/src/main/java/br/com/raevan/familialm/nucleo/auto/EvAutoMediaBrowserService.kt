package br.com.raevan.familialm.nucleo.auto

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.content.ContextCompat
import androidx.media.MediaBrowserServiceCompat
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
 * Serviço Oficial MediaBrowserServiceCompat + MediaSessionCompat da Ev Soberana para Android Auto.
 * Compatível 100% com veículos reais mesmo em APKs instalados via OTA (fora da Google Play Store),
 * exibindo o app no Launcher do Android Auto e também no card Split-Screen ao lado do Waze/Maps!
 */
class EvAutoMediaBrowserService : MediaBrowserServiceCompat() {

    companion object {
        private const val ROOT_ID = "ev_auto_root"
        private const val TAB_CONVERSAR = "tab_conversar"
        private const val TAB_ATALHOS = "tab_atalhos"

        private const val CMD_VOZ_LIVRE = "cmd_voz_livre"
        private const val CMD_REPETIR = "cmd_repetir_resposta"
        private const val CMD_POPUP_WAZE = "cmd_popup_waze"
        private const val CMD_CASA = "cmd_resumo_casa"
        private const val CMD_AGENDA = "cmd_agenda_hoje"
        private const val CMD_FINANCAS = "cmd_financas_pluggy"
        private const val CMD_EMAILS = "cmd_emails_importantes"

        private const val CUSTOM_ACTION_FALAR = "br.com.raevan.familialm.CUSTOM_ACTION_FALAR_EV"

        private const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        private const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var sintetizador: SintetizadorVozEv
    private var jobConversa: Job? = null

    private var ultimaPergunta: String = "Toque em Play ou '🎙️ Falar' para conversar"
    private var ultimaResposta: String = "Olá! Sou a Ev no Android Auto. Posso ouvir você, checar a casa, agenda, finanças e e-mails."

    override fun onCreate() {
        super.onCreate()
        runCatching { GerenciadorSessao.inicializar(applicationContext) }
        sintetizador = SintetizadorVozEv(applicationContext)

        mediaSession = MediaSessionCompat(this, "EvAutoMediaSession").apply {
            setCallback(EvMediaSessionCallback())
            isActive = true
        }
        sessionToken = mediaSession.sessionToken

        atualizarTelaCarro(
            titulo = "✨ Ev Soberana • Pronta para falar",
            subtitulo = ultimaPergunta,
            estado = PlaybackStateCompat.STATE_PAUSED
        )
    }

    override fun onDestroy() {
        jobConversa?.cancel()
        runCatching { sintetizador.encerrar() }
        runCatching {
            mediaSession.isActive = false
            mediaSession.release()
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot {
        val extras = Bundle().apply {
            putBoolean(CONTENT_STYLE_SUPPORTED, true)
            putInt(CONTENT_STYLE_BROWSABLE_HINT, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
            putInt(CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
        }
        return BrowserRoot(ROOT_ID, extras)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        val iconeMic = uriRecurso(R.drawable.ic_ev_mic_tile)
        val itens = mutableListOf<MediaBrowserCompat.MediaItem>()

        when (parentId) {
            ROOT_ID -> {
                itens.add(
                    criarItem(
                        id = TAB_CONVERSAR,
                        titulo = "🎙️ Conversar",
                        subtitulo = "Voz livre com a Ev no carro",
                        iconeUri = iconeMic,
                        navegavel = true
                    )
                )
                itens.add(
                    criarItem(
                        id = TAB_ATALHOS,
                        titulo = "⚡ Atalhos Rápidos",
                        subtitulo = "Casa, Agenda, Finanças Pluggy e E-mails",
                        iconeUri = iconeMic,
                        navegavel = true
                    )
                )
            }

            TAB_CONVERSAR -> {
                itens.add(
                    criarItem(
                        id = CMD_VOZ_LIVRE,
                        titulo = "🎙️ Falar com a Ev Agora",
                        subtitulo = "Toque para falar pelo microfone do carro",
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
                itens.add(
                    criarItem(
                        id = CMD_REPETIR,
                        titulo = "🔊 Ouvir Última Resposta da Ev",
                        subtitulo = ultimaResposta.take(80),
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
                itens.add(
                    criarItem(
                        id = CMD_POPUP_WAZE,
                        titulo = "💬 Enviar Pop-up de Voz p/ Waze & Maps",
                        subtitulo = "Permite conversar sem sair da tela do mapa",
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
            }

            TAB_ATALHOS -> {
                itens.add(
                    criarItem(
                        id = CMD_CASA,
                        titulo = "🏠 Status da Casa Conectada",
                        subtitulo = "Luzes, clima e sensores em 2 frases",
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
                itens.add(
                    criarItem(
                        id = CMD_AGENDA,
                        titulo = "📅 Minha Agenda de Hoje",
                        subtitulo = "Ouvir compromissos do dia",
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
                itens.add(
                    criarItem(
                        id = CMD_FINANCAS,
                        titulo = "💰 Finanças & Saldo Pluggy",
                        subtitulo = "Entradas, contas a pagar e saldo do mês",
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
                itens.add(
                    criarItem(
                        id = CMD_EMAILS,
                        titulo = "📧 E-mails Importantes",
                        subtitulo = "Resumo rápido da caixa de entrada",
                        iconeUri = iconeMic,
                        navegavel = false
                    )
                )
            }
        }

        result.sendResult(itens)
    }

    private fun criarItem(
        id: String,
        titulo: String,
        subtitulo: String,
        iconeUri: Uri,
        navegavel: Boolean
    ): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(titulo)
            .setSubtitle(subtitulo)
            .setIconUri(iconeUri)
            .build()
        val flag = if (navegavel) {
            MediaBrowserCompat.MediaItem.FLAG_BROWSABLE
        } else {
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        }
        return MediaBrowserCompat.MediaItem(desc, flag)
    }

    private fun uriRecurso(resId: Int): Uri {
        return Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://$packageName/$resId")
    }

    private fun atualizarTelaCarro(
        titulo: String,
        subtitulo: String,
        estado: Int
    ) {
        val acoesPadrao = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
            PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS

        val acaoMicrofone = PlaybackStateCompat.CustomAction.Builder(
            CUSTOM_ACTION_FALAR,
            "Falar com a Ev",
            R.drawable.ic_ev_mic_tile
        ).build()

        val playbackState = PlaybackStateCompat.Builder()
            .setActions(acoesPadrao)
            .setState(estado, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f)
            .addCustomAction(acaoMicrofone)
            .build()

        val art = runCatching {
            BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
        }.getOrNull()

        val metaBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, CMD_VOZ_LIVRE)
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, titulo)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitulo)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Familia OS • Ev Soberana")
        if (art != null) {
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art)
        }

        mediaSession.isActive = true
        mediaSession.setMetadata(metaBuilder.build())
        mediaSession.setPlaybackState(playbackState)
    }

    private inner class EvMediaSessionCallback : MediaSessionCompat.Callback() {
        override fun onPrepare() {
            atualizarTelaCarro(
                titulo = "✨ Ev Soberana • Pronta no Carro",
                subtitulo = "Toque Play ou no Microfone para falar",
                estado = PlaybackStateCompat.STATE_PAUSED
            )
        }

        override fun onPlay() {
            iniciarEscutaVozCarro()
        }

        override fun onSkipToNext() {
            iniciarEscutaVozCarro()
        }

        override fun onSkipToPrevious() {
            falarTextoNoCarro(ultimaResposta, ultimaPergunta)
        }

        override fun onPause() {
            pararTudo()
        }

        override fun onStop() {
            pararTudo()
        }

        override fun onCustomAction(action: String?, extras: Bundle?) {
            if (action == CUSTOM_ACTION_FALAR) {
                iniciarEscutaVozCarro()
            }
        }

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            val q = query?.trim().orEmpty()
            if (q.isNotBlank()) {
                consultarEvEFalar(q)
            } else {
                iniciarEscutaVozCarro()
            }
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            when (mediaId) {
                CMD_VOZ_LIVRE -> iniciarEscutaVozCarro()
                CMD_REPETIR -> falarTextoNoCarro(ultimaResposta, ultimaPergunta)
                CMD_POPUP_WAZE -> {
                    NotificadorAutoEv.enviarMensagemParaCarro(
                        context = applicationContext,
                        textoEv = "Oi! Estou ativa no Waze/Maps. Toque em Responder para falar comigo!"
                    )
                    falarTextoNoCarro(
                        "Enviei um card de conversa para o painel do mapa. Você pode responder por lá quando quiser!",
                        "Pop-up enviado para o painel"
                    )
                }
                CMD_CASA -> consultarEvEFalar("Me dê um resumo rápido em 2 frases de como está a casa agora.")
                CMD_AGENDA -> consultarEvEFalar("Quais são os meus compromissos de hoje na agenda? Responda curto.")
                CMD_FINANCAS -> consultarEvEFalar("Como estão nossas finanças deste mês e quanto temos a pagar?")
                CMD_EMAILS -> consultarEvEFalar("Tem algum e-mail importante ou boleto recente na minha caixa de entrada?")
                else -> iniciarEscutaVozCarro()
            }
        }
    }

    private fun pararTudo() {
        jobConversa?.cancel()
        sintetizador.parar(manterFocoAudio = false)
        atualizarTelaCarro(
            titulo = "✨ Ev Soberana • Pausada",
            subtitulo = "Toque Play ou no Microfone para falar novamente",
            estado = PlaybackStateCompat.STATE_PAUSED
        )
    }

    private fun falarTextoNoCarro(texto: String, subtitulo: String) {
        val prefs = PreferenciasAssistenteEv.obter(applicationContext)
        sintetizador.solicitarFocoParaConversa()
        atualizarTelaCarro(
            titulo = texto.take(120),
            subtitulo = subtitulo.take(90),
            estado = PlaybackStateCompat.STATE_PLAYING
        )
        sintetizador.falar(
            texto = texto,
            vozId = prefs.vozEvId,
            liberarMusicaAoTerminar = false,
            aoConcluir = {
                atualizarTelaCarro(
                    titulo = texto.take(120),
                    subtitulo = "Toque Play ou 🎙️ para fazer outra pergunta",
                    estado = PlaybackStateCompat.STATE_PAUSED
                )
            }
        )
    }

    @SuppressLint("MissingPermission")
    private fun iniciarEscutaVozCarro() {
        val temMic = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!temMic) {
            atualizarTelaCarro(
                titulo = "Permita o Microfone no celular",
                subtitulo = "Abra o app Familia OS uma vez para liberar o microfone",
                estado = PlaybackStateCompat.STATE_PAUSED
            )
            return
        }

        jobConversa?.cancel()
        sintetizador.parar(manterFocoAudio = true)
        sintetizador.solicitarFocoParaConversa()
        SintetizadorVozEv.tocarSinalAcionamentoOkEv()

        atualizarTelaCarro(
            titulo = "🎙️ Ouvindo você... Pode falar!",
            subtitulo = "Fale sua pergunta ou comando para a Ev",
            estado = PlaybackStateCompat.STATE_PLAYING
        )

        jobConversa = scope.launch {
            val wav = withContext(Dispatchers.IO) { capturarWavRapidoCarro() }
            if (wav == null) {
                atualizarTelaCarro(
                    titulo = "Não ouvi nenhuma fala",
                    subtitulo = "Toque Play ou 🎙️ para tentar novamente",
                    estado = PlaybackStateCompat.STATE_PAUSED
                )
                return@launch
            }

            atualizarTelaCarro(
                titulo = "⚡ Transcrevendo sua fala...",
                subtitulo = "Aguarde um instante",
                estado = PlaybackStateCompat.STATE_BUFFERING
            )

            val texto = ClienteMuseApi.transcreverAudioPrivado(wav, "audio/wav")
            runCatching { wav.delete() }

            if (texto.isNullOrBlank()) {
                atualizarTelaCarro(
                    titulo = "Não consegui entender o áudio",
                    subtitulo = "Toque Play ou 🎙️ para falar novamente",
                    estado = PlaybackStateCompat.STATE_PAUSED
                )
                return@launch
            }

            consultarEvEFalar(texto)
        }
    }

    private fun consultarEvEFalar(pergunta: String) {
        val limpa = pergunta.trim()
        if (limpa.isBlank()) return

        jobConversa?.cancel()
        sintetizador.parar(manterFocoAudio = true)
        sintetizador.solicitarFocoParaConversa()

        ultimaPergunta = "Você: $limpa"
        atualizarTelaCarro(
            titulo = "⚡ Ev pensando...",
            subtitulo = ultimaPergunta,
            estado = PlaybackStateCompat.STATE_BUFFERING
        )

        jobConversa = scope.launch {
            val prefs = PreferenciasAssistenteEv.obter(applicationContext)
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

            ultimaResposta = resp.resposta
            notifyChildrenChanged(TAB_CONVERSAR)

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

            atualizarTelaCarro(
                titulo = resp.resposta.take(140),
                subtitulo = ultimaPergunta.take(90),
                estado = PlaybackStateCompat.STATE_PLAYING
            )

            sintetizador.falar(
                texto = resp.resposta,
                vozId = prefs.vozEvId,
                audioPrimeiraFraseB64 = resp.audioPrimeiraFraseB64,
                textoRestanteOverride = resp.textoRestanteTts,
                liberarMusicaAoTerminar = false,
                aoConcluir = {
                    atualizarTelaCarro(
                        titulo = resp.resposta.take(140),
                        subtitulo = "Toque Play ou 🎙️ para continuar conversando",
                        estado = PlaybackStateCompat.STATE_PAUSED
                    )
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

            val tempFile = File(cacheDir, "ev_auto_${System.currentTimeMillis()}.wav")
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
