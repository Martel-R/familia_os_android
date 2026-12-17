package br.com.raevan.familialm.nucleo.assistente

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

data class PerfilVozEv(
    val id: String,
    val nome: String,
    val emoji: String,
    val subtitulo: String,
    val pitchOffline: Float,
    val rateOffline: Float,
    val frasePrevia: String
)

/**
 * Sintetizador de Voz Neural Fofinha da Ev (com cache MP3 local + fallback offline fofinho
 * e sinal sonoro melódico "Plim-Plim!" para confirmação instantânea do "Ok Ev").
 */
class SintetizadorVozEv(context: Context) {

    companion object {
        const val VOZ_PADRAO_ID = "fofinha_doce"
        private const val TTS_API_URL = "https://ai-familia.martel.page/api/muse/tts"

        val CATALOGO_VOZES: List<PerfilVozEv> = listOf(
            PerfilVozEv(
                id = "fofinha_doce",
                nome = "Mel",
                emoji = "🌸",
                subtitulo = "Fofinha & Doce",
                pitchOffline = 1.28f,
                rateOffline = 1.06f,
                frasePrevia = "Oii família! Eu sou a Ev, com a minha voz nova bem fofinha e carinhosa!"
            ),
            PerfilVozEv(
                id = "mascote_kawaii",
                nome = "Pipoca",
                emoji = "🎀",
                subtitulo = "Mascotinha Kawaii",
                pitchOffline = 1.38f,
                rateOffline = 1.09f,
                frasePrevia = "Oii! Eu sou a Ev mascotinha! Prontinha pra cuidar da nossa casa!"
            ),
            PerfilVozEv(
                id = "jovem_animada",
                nome = "Bia",
                emoji = "✨",
                subtitulo = "Jovem & Animada",
                pitchOffline = 1.22f,
                rateOffline = 1.08f,
                frasePrevia = "Oi pessoal! Aqui é a Ev! O que vamos organizar juntos hoje?"
            ),
            PerfilVozEv(
                id = "meiga_suave",
                nome = "Luna",
                emoji = "💖",
                subtitulo = "Meiga & Calminha",
                pitchOffline = 1.18f,
                rateOffline = 1.02f,
                frasePrevia = "Olá! Eu sou a Ev. Estou aqui pertinho sempre que você precisar."
            ),
            PerfilVozEv(
                id = "natural_clara",
                nome = "Clara",
                emoji = "🌿",
                subtitulo = "Natural & Simpática",
                pitchOffline = 1.10f,
                rateOffline = 1.04f,
                frasePrevia = "Olá família! Tudo certinho por aqui, pode contar comigo!"
            )
        )

        fun obterPerfil(vozId: String?): PerfilVozEv {
            if (vozId.isNullOrBlank()) return CATALOGO_VOZES.first()
            return CATALOGO_VOZES.firstOrNull { it.id == vozId } ?: CATALOGO_VOZES.first()
        }

        fun limparTextoParaFala(texto: String): String {
            if (texto.isBlank()) return ""
            return texto
                .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("[*_`#~>|]+"), " ")
                .replace(Regex("(?m)^\\s*[-•]\\s*"), "")
                .replace(Regex("AES-256-GCM", RegexOption.IGNORE_CASE), "")
                .replace(Regex("[\\p{So}\\p{Cn}]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        /**
         * Toca um sinal sonoro cristalino e fofinho ("Plim-Plim ✨": Sol5 -> Ré6) em memória
         * no canal de mídia, funcionando mesmo se a campainha do celular estiver no silencioso.
         */
        fun tocarSinalAcionamentoOkEv() {
            Thread {
                runCatching {
                    val sampleRate = 24000
                    val duracaoTotalSeg = 0.24
                    val totalSamples = (sampleRate * duracaoTotalSeg).toInt()
                    val pcm = ShortArray(totalSamples)
                    val meio = totalSamples / 2

                    for (i in 0 until totalSamples) {
                        val ehSegundaNota = i >= meio
                        val idxNota = if (ehSegundaNota) i - meio else i
                        val tamNota = if (ehSegundaNota) totalSamples - meio else meio
                        val freq = if (ehSegundaNota) 1174.66 else 783.99 // Sol5 -> Ré6
                        val progresso = idxNota.toDouble() / tamNota.toDouble()
                        val ataque = (idxNota.toDouble() / (sampleRate * 0.012)).coerceAtMost(1.0)
                        val decaimento = (1.0 - progresso).coerceAtLeast(0.0)
                        val envelope = ataque * decaimento * decaimento
                        val onda = sin(2.0 * PI * freq * (idxNota.toDouble() / sampleRate)) +
                            0.25 * sin(2.0 * PI * (freq * 2.0) * (idxNota.toDouble() / sampleRate))
                        pcm[i] = (onda * envelope * 14500).toInt().coerceIn(
                            Short.MIN_VALUE.toInt(),
                            Short.MAX_VALUE.toInt()
                        ).toShort()
                    }

                    val track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(pcm.size * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()

                    track.write(pcm, 0, pcm.size)
                    track.play()
                    Thread.sleep(290L)
                    runCatching { track.stop() }
                    runCatching { track.release() }
                }
            }.start()
        }
    }

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var jobAtual: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequestAtual: AudioFocusRequest? = null
    private var focoAudioAtivo = false
    private var ttsFallback: TextToSpeech? = null
    private var ttsPronto = false
    private var callbackInicioAtual: (() -> Unit)? = null
    private var callbackFimAtual: (() -> Unit)? = null

    /**
     * Pausa (ou baixa o volume) da música do Spotify / YouTube Music / Bluetooth / Android Auto
     * enquanto o usuário conversa com a Ev, permitindo retomada automática ao encerrar a conversa.
     */
    fun solicitarFocoParaConversa() {
        if (focoAudioAtivo) return
        runCatching {
            val am = audioManager ?: return
            val pausar = PreferenciasAssistenteEv.obter(appContext).pausarMusicaDuranteConversa
            val tipoFoco = if (pausar) {
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            } else {
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(tipoFoco)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(pausar)
                .setOnAudioFocusChangeListener { /* Mantemos estado limpo */ }
                .build()
            val res = am.requestAudioFocus(req)
            if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                audioFocusRequestAtual = req
                focoAudioAtivo = true
            }
        }
    }

    /**
     * Devolve o foco de áudio ao sistema para que o player de música volte a tocar sozinho!
     */
    fun liberarFocoParaRetomarMusica() {
        runCatching {
            val am = audioManager
            val req = audioFocusRequestAtual
            if (am != null && req != null) {
                am.abandonAudioFocusRequest(req)
            }
        }
        audioFocusRequestAtual = null
        focoAudioAtivo = false
    }

    init {
        ttsFallback = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsFallback?.language = Locale("pt", "BR")
                selecionarMelhorVozFemininaLocal(ttsFallback)
                ttsFallback?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { callbackInicioAtual?.invoke() }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { callbackFimAtual?.invoke() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { callbackFimAtual?.invoke() }
                    }
                })
                ttsPronto = true
            }
        }
    }

    private fun selecionarMelhorVozFemininaLocal(tts: TextToSpeech?) {
        runCatching {
            val vozes = tts?.voices.orEmpty().filter {
                it.locale.language.equals("pt", ignoreCase = true) &&
                    (it.locale.country.equals("BR", ignoreCase = true) || it.name.contains("pt-br", ignoreCase = true))
            }
            val melhor: Voice? = vozes
                .sortedWith(
                    compareByDescending<Voice> { v ->
                        val n = v.name.lowercase()
                        when {
                            n.contains("afs") || n.contains("female") || n.contains("francisca") || n.contains("thalita") || n.contains("luciana") -> 3
                            !n.contains("male") && !n.contains("antonio") && !n.contains("ptd") -> 2
                            else -> 0
                        }
                    }.thenByDescending { it.quality }
                )
                .firstOrNull()
            if (melhor != null) {
                tts?.voice = melhor
            }
        }
    }

    private fun dividirPrimeiraFrase(textoLimpo: String): Pair<String, String> {
        if (textoLimpo.length <= 135) return textoLimpo to ""
        val regex = Regex("^(.{20,175}?[.!?])(?:\\s+|$)(.*)$")
        val match = regex.find(textoLimpo)
        if (match != null) {
            return match.groupValues[1].trim() to match.groupValues[2].trim()
        }
        val corte = textoLimpo.take(140).substringBeforeLast(" ", textoLimpo.take(140)).trim()
        val resto = textoLimpo.drop(corte.length).trim()
        return corte to resto
    }

    fun falar(
        texto: String,
        vozId: String? = null,
        audioPrimeiraFraseB64: String? = null,
        textoRestanteOverride: String? = null,
        liberarMusicaAoTerminar: Boolean = false,
        aoIniciar: (() -> Unit)? = null,
        aoConcluir: (() -> Unit)? = null
    ) {
        parar(manterFocoAudio = true)
        val textoLimpo = limparTextoParaFala(texto)
        if (textoLimpo.isBlank()) {
            if (liberarMusicaAoTerminar) liberarFocoParaRetomarMusica()
            aoConcluir?.invoke()
            return
        }

        solicitarFocoParaConversa()

        val perfil = obterPerfil(vozId ?: PreferenciasAssistenteEv.obter(appContext).vozEvId)
        val aoConcluirFinal: () -> Unit = {
            if (liberarMusicaAoTerminar) {
                liberarFocoParaRetomarMusica()
            }
            aoConcluir?.invoke()
        }
        callbackInicioAtual = aoIniciar
        callbackFimAtual = aoConcluirFinal

        jobAtual = scope.launch {
            // 1. Caminho Ultra-Rápido: 1ª frase já veio sintetizada em Base64 junto com /api/muse/agent (0ms de rede TTS!)
            if (!audioPrimeiraFraseB64.isNullOrBlank()) {
                val arqPrimeira = salvarMp3InlineCache(audioPrimeiraFraseB64, perfil.id, textoLimpo.take(64))
                val restanteLimpo = limparTextoParaFala(textoRestanteOverride.orEmpty())
                val deferredRestante = if (restanteLimpo.isNotBlank()) {
                    async { obterOuBaixarMp3Neural(restanteLimpo, perfil.id) }
                } else null

                if (arqPrimeira != null && arqPrimeira.exists() && arqPrimeira.length() > 200L) {
                    withContext(Dispatchers.Main) {
                        tocarArquivoMp3ComEncadeamento(
                            arquivoPrincipal = arqPrimeira,
                            perfil = perfil,
                            textoFallback = textoLimpo,
                            obterProximoArquivo = if (deferredRestante != null) {
                                { deferredRestante.await() to restanteLimpo }
                            } else null,
                            aoConcluirTudo = aoConcluirFinal
                        )
                    }
                    return@launch
                }
            }

            // 2. Sentence-Streaming Local: divide na 1ª frase curta para começar a falar em ~250ms enquanto baixa o resto!
            val (primeiraFrase, restante) = dividirPrimeiraFrase(textoLimpo)
            val deferredRestante = if (restante.isNotBlank()) {
                async { obterOuBaixarMp3Neural(restante, perfil.id) }
            } else null

            val arquivoMp3 = obterOuBaixarMp3Neural(primeiraFrase, perfil.id)
            if (arquivoMp3 != null && arquivoMp3.exists() && arquivoMp3.length() > 200L) {
                withContext(Dispatchers.Main) {
                    tocarArquivoMp3ComEncadeamento(
                        arquivoPrincipal = arquivoMp3,
                        perfil = perfil,
                        textoFallback = textoLimpo,
                        obterProximoArquivo = if (deferredRestante != null) {
                            { deferredRestante.await() to restante }
                        } else null,
                        aoConcluirTudo = aoConcluirFinal
                    )
                }
            } else {
                deferredRestante?.cancel()
                withContext(Dispatchers.Main) {
                    falarComFallbackOfflineFofinho(textoLimpo, perfil)
                }
            }
        }
    }

    private fun salvarMp3InlineCache(b64: String, vozId: String, semente: String): File? {
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            if (bytes.size <= 200) return null
            val pastaCache = File(appContext.cacheDir, "ev_tts_cache").apply { mkdirs() }
            val hash = sha256Hex("inline|$vozId|$semente|${bytes.size}")
            val destino = File(pastaCache, "$hash.mp3")
            if (!destino.exists() || destino.length() != bytes.size.toLong()) {
                destino.writeBytes(bytes)
            }
            destino
        } catch (_: Exception) {
            null
        }
    }

    private fun obterOuBaixarMp3Neural(textoLimpo: String, vozId: String): File? {
        return try {
            val pastaCache = File(appContext.cacheDir, "ev_tts_cache").apply { mkdirs() }
            val hash = sha256Hex("$vozId|$textoLimpo")
            val destino = File(pastaCache, "$hash.mp3")
            if (destino.exists() && destino.length() > 200L) {
                return destino
            }

            val conn = (URL(TTS_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4500
                readTimeout = 7000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val payload = JSONObject().apply {
                put("texto", textoLimpo)
                put("voz_id", vozId)
            }.toString()

            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) {
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size > 200) {
                    destino.writeBytes(bytes)
                    return destino
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun tocarArquivoMp3ComEncadeamento(
        arquivoPrincipal: File,
        perfil: PerfilVozEv,
        textoFallback: String,
        obterProximoArquivo: (suspend () -> Pair<File?, String>)? = null,
        jaNotificouInicio: Boolean = false,
        aoConcluirTudo: () -> Unit
    ) {
        try {
            liberarMediaPlayer()
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(arquivoPrincipal.absolutePath)
                setOnPreparedListener { player ->
                    if (!jaNotificouInicio) {
                        callbackInicioAtual?.invoke()
                    }
                    player.start()
                }
                setOnCompletionListener {
                    liberarMediaPlayer()
                    if (obterProximoArquivo != null) {
                        jobAtual = scope.launch {
                            val (proxArq, proxTexto) = runCatching { obterProximoArquivo() }
                                .getOrDefault(null to "")
                            withContext(Dispatchers.Main) {
                                if (proxArq != null && proxArq.exists() && proxArq.length() > 200L) {
                                    tocarArquivoMp3ComEncadeamento(
                                        arquivoPrincipal = proxArq,
                                        perfil = perfil,
                                        textoFallback = proxTexto,
                                        obterProximoArquivo = null,
                                        jaNotificouInicio = true,
                                        aoConcluirTudo = aoConcluirTudo
                                    )
                                } else if (proxTexto.isNotBlank()) {
                                    falarComFallbackOfflineFofinho(proxTexto, perfil)
                                } else {
                                    aoConcluirTudo()
                                }
                            }
                        }
                    } else {
                        aoConcluirTudo()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    liberarMediaPlayer()
                    falarComFallbackOfflineFofinho(textoFallback, perfil)
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            falarComFallbackOfflineFofinho(textoFallback, perfil)
        }
    }

    private fun falarComFallbackOfflineFofinho(textoLimpo: String, perfil: PerfilVozEv) {
        val tts = ttsFallback
        if (tts != null && ttsPronto) {
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts.setPitch(perfil.pitchOffline)
            tts.setSpeechRate(perfil.rateOffline)
            tts.speak(textoLimpo, TextToSpeech.QUEUE_FLUSH, null, "ev_off_${System.currentTimeMillis()}")
        } else {
            callbackFimAtual?.invoke()
        }
    }

    fun parar(manterFocoAudio: Boolean = false) {
        jobAtual?.cancel()
        jobAtual = null
        liberarMediaPlayer()
        runCatching { ttsFallback?.stop() }
        if (!manterFocoAudio) {
            liberarFocoParaRetomarMusica()
        }
    }

    fun encerrar() {
        parar(manterFocoAudio = false)
        runCatching { ttsFallback?.shutdown() }
        ttsFallback = null
    }

    private fun liberarMediaPlayer() {
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
    }

    private fun sha256Hex(valor: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(valor.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
