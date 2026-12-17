package br.com.raevan.familialm.apresentacao.assistente

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import br.com.raevan.familialm.MainActivity
import br.com.raevan.familialm.apresentacao.muse.AvatarMuseAnimado
import br.com.raevan.familialm.dados.rede.ClienteSupabase
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.CacheConversaEv
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.ConfigAvatarMuse
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.EstadoAnimacaoAvatar
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import br.com.raevan.familialm.nucleo.assistente.PreferenciasAssistenteEv
import br.com.raevan.familialm.nucleo.assistente.ServicoWakeWordEv
import br.com.raevan.familialm.nucleo.assistente.SintetizadorVozEv
import br.com.raevan.familialm.nucleo.tema.TemaHomeHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Overlay Externo Transparente da Ev (estilo Google / Gemini Live Pill + Glow Aurora nas bordas)
 * com Modo "Live Conversation" (conversa direta contínua ida-e-volta sem tocar na tela)
 * e captura passiva via AudioRecord 16kHz PCM que NÃO pausa a música do usuário!
 */
class EvAssistActivity : ComponentActivity() {

    private val gatilhoNovaIntent = mutableStateOf(0L)
    private val comandoInicialState = mutableStateOf<String?>(null)
    private val escopoForcadoState = mutableStateOf<EscopoMuse?>(null)
    private val iniciarLiveState = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        runCatching { ClienteSupabase.inicializar(applicationContext) }
        runCatching { GerenciadorSessao.inicializar(applicationContext) }
        runCatching { CacheConversaEv.inicializar(applicationContext) }
        PreferenciasAssistenteEv.inicializar(applicationContext)
        ServicoWakeWordEv.notificarOverlayVisivel(applicationContext, true)
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(4211) }

        extrairExtrasIntent(intent)

        setContent {
            TemaHomeHub {
                OverlayExternoLiveEv(
                    gatilhoSessao = gatilhoNovaIntent.value,
                    comandoInicial = comandoInicialState.value,
                    escopoForcado = escopoForcadoState.value,
                    iniciarEmModoLive = iniciarLiveState.value,
                    aoConsumirComandoInicial = { comandoInicialState.value = null },
                    aoFechar = { finish() },
                    aoAbrirRotaApp = { rota ->
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                putExtra("EXTRA_ABRIR_ABA", rota)
                            }
                        )
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ServicoWakeWordEv.notificarOverlayVisivel(applicationContext, true)
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(4211) }
        extrairExtrasIntent(intent)
        gatilhoNovaIntent.value = System.currentTimeMillis()
    }

    private fun extrairExtrasIntent(intent: Intent?) {
        val cmd = intent?.getStringExtra(EXTRA_COMANDO_INICIAL)?.trim()?.takeIf { it.isNotBlank() }
        comandoInicialState.value = cmd
        val escStr = intent?.getStringExtra(EXTRA_ESCOPO_INICIAL)
        escopoForcadoState.value = escStr?.let { EscopoMuse.deValor(it) }
        iniciarLiveState.value = intent?.getBooleanExtra(EXTRA_INICIAR_MODO_LIVE, true) ?: true
    }

    override fun onStop() {
        ServicoWakeWordEv.notificarOverlayVisivel(applicationContext, false)
        super.onStop()
    }

    override fun onDestroy() {
        ServicoWakeWordEv.notificarOverlayVisivel(applicationContext, false)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ORIGEM_ACIONAMENTO = "EXTRA_ORIGEM_ACIONAMENTO"
        const val EXTRA_COMANDO_INICIAL = "EXTRA_COMANDO_INICIAL"
        const val EXTRA_ESCOPO_INICIAL = "EXTRA_ESCOPO_INICIAL"
        const val EXTRA_INICIAR_MODO_LIVE = "EXTRA_INICIAR_MODO_LIVE"
    }
}

private val FRASES_ENCERRAR_LIVE = listOf(
    "tchau ev",
    "ate logo ev",
    "encerrar conversa",
    "pode fechar",
    "fechar conversa",
    "parar conversa"
)

@Composable
private fun OverlayExternoLiveEv(
    gatilhoSessao: Long,
    comandoInicial: String?,
    escopoForcado: EscopoMuse?,
    iniciarEmModoLive: Boolean,
    aoConsumirComandoInicial: () -> Unit,
    aoFechar: () -> Unit,
    aoAbrirRotaApp: (String) -> Unit
) {
    val contexto = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by PreferenciasAssistenteEv.estado.collectAsState()

    var escopoAtivo by remember(escopoForcado) {
        mutableStateOf(escopoForcado ?: prefs.escopoPadrao)
    }
    var modoLiveAtivo by remember(iniciarEmModoLive) { mutableStateOf(iniciarEmModoLive) }
    var mostrarCampoTeclado by remember { mutableStateOf(false) }
    var mostrarAtalhosCasa by remember { mutableStateOf(false) }
    var mostrarMenuOpcoes by remember { mutableStateOf(false) }
    var mostrarHistoricoRecente by remember { mutableStateOf(false) }

    var estadoAvatar by remember { mutableStateOf(EstadoAnimacaoAvatar.IDLE) }
    var avatarFamilia by remember { mutableStateOf(ConfigAvatarMuse.PADRAO_FAMILIA) }
    var avatarPessoal by remember { mutableStateOf(ConfigAvatarMuse.PADRAO_PESSOAL) }
    var nomeAgente by remember { mutableStateOf("Ev") }

    var textoDigitado by remember { mutableStateOf("") }
    var transcricaoUsuario by remember { mutableStateOf("") }
    var respostaEv by remember { mutableStateOf("") }
    var statusPill by remember { mutableStateOf("Perguntar à Ev...") }
    var gravandoAudio by remember { mutableStateOf(false) }
    var nivelVozNormalizado by remember { mutableFloatStateOf(0.15f) }

    var jobCapturaVoz by remember { mutableStateOf<Job?>(null) }
    val sintetizadorVoz = remember(contexto) { SintetizadorVozEv(contexto) }

    val familiaId = remember {
        runCatching { GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva() }
            .getOrDefault(GerenciadorSessao.DEFAULT_FAMILIA_ID)
    }
    val uidAtual = remember {
        runCatching { GerenciadorSessao.obterInstancia().obterUsuarioIdAtivo().takeIf { it.isNotBlank() } }.getOrNull()
    }

    LaunchedEffect(familiaId, escopoAtivo) {
        runCatching {
            val visao = ClienteMuseApi.obterOverviewCompleto(
                familiaId = familiaId,
                usuarioId = uidAtual,
                escopo = escopoAtivo
            )
            avatarFamilia = visao.config.avatarFamilia
            avatarPessoal = visao.config.avatarMusePessoal
            nomeAgente = if (escopoAtivo == EscopoMuse.PESSOAL) visao.config.nomeMusePessoal else visao.config.nomeAgenteFamilia
        }
    }

    DisposableEffect(sintetizadorVoz) {
        onDispose {
            jobCapturaVoz?.cancel()
            sintetizadorVoz.encerrar()
        }
    }

    lateinit var iniciarEscutaPassivaSemPararMusica: () -> Unit

    fun enviarPerguntaParaEv(pergunta: String) {
        val limpa = pergunta.trim()
        if (limpa.isBlank()) {
            estadoAvatar = EstadoAnimacaoAvatar.IDLE
            statusPill = if (modoLiveAtivo) "Live • Pode falar com a $nomeAgente" else "Perguntar à $nomeAgente..."
            return
        }

        val norm = limpa.lowercase()
            .replace("á", "a").replace("é", "e").replace("ê", "e")
        val pediuParaFechar = FRASES_ENCERRAR_LIVE.any { norm.contains(it) }

        transcricaoUsuario = limpa
        textoDigitado = ""
        estadoAvatar = EstadoAnimacaoAvatar.PENSANDO
        statusPill = "⚡ $nomeAgente pensando..."
        sintetizadorVoz.parar(manterFocoAudio = true)
        sintetizadorVoz.solicitarFocoParaConversa()

        if (pediuParaFechar) {
            val despedida = "Até já! Estarei por aqui se precisar!"
            respostaEv = despedida
            modoLiveAtivo = false
            if (prefs.responderPorVoz) {
                sintetizadorVoz.falar(
                    texto = despedida,
                    vozId = prefs.vozEvId,
                    liberarMusicaAoTerminar = true,
                    aoIniciar = { estadoAvatar = EstadoAnimacaoAvatar.FALANDO },
                    aoConcluir = { aoFechar() }
                )
            } else {
                sintetizadorVoz.liberarFocoParaRetomarMusica()
                aoFechar()
            }
            return
        }

        scope.launch {
            val gs = runCatching { GerenciadorSessao.obterInstancia() }.getOrNull()
            val unome = gs?.obterUsuarioNomeAtivo()?.takeIf { it.isNotBlank() } ?: "Família"
            val uperfil = gs?.obterUsuarioPerfilAtivo()?.takeIf { it.isNotBlank() } ?: "pai_admin"

            CacheConversaEv.adicionarMensagem(
                familiaId = familiaId,
                escopo = escopoAtivo,
                usuarioId = uidAtual,
                mensagem = MensagemMuse(
                    id = "u-${System.currentTimeMillis()}",
                    escopo = escopoAtivo.valorApi,
                    superficie = if (modoLiveAtivo) "ev_live_conversation" else "assistente_android_voz",
                    papel = "user",
                    conteudo = limpa
                )
            )

            val resp = ClienteMuseApi.conversarComMuse(
                mensagem = limpa,
                familiaId = familiaId,
                usuarioId = uidAtual,
                usuarioNome = unome,
                usuarioPerfil = uperfil,
                escopo = escopoAtivo,
                superficie = if (modoLiveAtivo) "ev_live_conversation" else "assistente_android_voz",
                incluirAudioTts = prefs.responderPorVoz,
                vozId = prefs.vozEvId
            )
            respostaEv = resp.resposta

            CacheConversaEv.adicionarMensagem(
                familiaId = familiaId,
                escopo = escopoAtivo,
                usuarioId = uidAtual,
                mensagem = MensagemMuse(
                    id = "a-${System.currentTimeMillis()}",
                    escopo = escopoAtivo.valorApi,
                    superficie = if (modoLiveAtivo) "ev_live_conversation" else "assistente_android_voz",
                    papel = "assistant",
                    conteudo = resp.resposta,
                    provedorIa = resp.provedorIa,
                    piiMascarado = resp.piiMascarado
                )
            )

            if (prefs.responderPorVoz && resp.resposta.isNotBlank()) {
                sintetizadorVoz.falar(
                    texto = resp.resposta,
                    vozId = prefs.vozEvId,
                    audioPrimeiraFraseB64 = resp.audioPrimeiraFraseB64,
                    textoRestanteOverride = resp.textoRestanteTts,
                    liberarMusicaAoTerminar = !modoLiveAtivo,
                    aoIniciar = {
                        estadoAvatar = EstadoAnimacaoAvatar.FALANDO
                        statusPill = "🌸 $nomeAgente falando..."
                    },
                    aoConcluir = {
                        estadoAvatar = EstadoAnimacaoAvatar.IDLE
                        if (modoLiveAtivo) {
                            scope.launch {
                                delay(220L)
                                if (modoLiveAtivo) {
                                    iniciarEscutaPassivaSemPararMusica()
                                }
                            }
                        } else {
                            sintetizadorVoz.liberarFocoParaRetomarMusica()
                            statusPill = "Perguntar à $nomeAgente..."
                        }
                    }
                )
            } else {
                estadoAvatar = EstadoAnimacaoAvatar.IDLE
                if (modoLiveAtivo) {
                    delay(260L)
                    iniciarEscutaPassivaSemPararMusica()
                } else {
                    sintetizadorVoz.liberarFocoParaRetomarMusica()
                    statusPill = "Perguntar à $nomeAgente..."
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    iniciarEscutaPassivaSemPararMusica = {
        val temMic = ContextCompat.checkSelfPermission(
            contexto,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (temMic) {
            sintetizadorVoz.parar(manterFocoAudio = true)
            jobCapturaVoz?.cancel()
            gravandoAudio = true
            estadoAvatar = EstadoAnimacaoAvatar.OUVINDO
            statusPill = if (modoLiveAtivo) "🎧 Live • Ouvindo você..." else "🎙️ Ouvindo você..."

            jobCapturaVoz = scope.launch(Dispatchers.IO) {
                val sampleRate = 16000
                val frameSamples = 320
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(frameSamples * 10)

                var recorder: AudioRecord? = null
                try {
                    recorder = runCatching {
                        AudioRecord(
                            MediaRecorder.AudioSource.VOICE_RECOGNITION,
                            sampleRate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            minBuf
                        )
                    }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                        ?: runCatching {
                            AudioRecord(
                                MediaRecorder.AudioSource.MIC,
                                sampleRate,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                minBuf
                            )
                        }.getOrNull()

                    if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                        withContext(Dispatchers.Main) {
                            gravandoAudio = false
                            estadoAvatar = EstadoAnimacaoAvatar.IDLE
                            statusPill = "Perguntar à $nomeAgente..."
                        }
                        return@launch
                    }

                    recorder.startRecording()
                    val buf = ShortArray(frameSamples)
                    val preRoll = ArrayDeque<ShortArray>(22)
                    val capturados = ArrayList<ShortArray>(450)

                    var pisoRms = 210.0
                    var detectouVoz = false
                    var liberouMusicaPorInatividade = false
                    var framesVoz = 0
                    var framesSilencio = 0
                    val inicioMs = System.currentTimeMillis()
                    val timeoutSemFalarMs = if (modoLiveAtivo) 16000L else 5500L
                    val timeoutRetomarMusicaLiveMs = 4200L

                    while (isActive && gravandoAudio) {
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
                        val normUi = ((rms - 150.0) / 2400.0).toFloat().coerceIn(0.08f, 1.0f)
                        nivelVozNormalizado = normUi

                        val limiarInicio = max(350.0, pisoRms * 2.2)
                        val limiarCont = max(250.0, pisoRms * 1.55)

                        if (!detectouVoz) {
                            if (rms >= limiarInicio) {
                                detectouVoz = true
                                framesVoz = 1
                                framesSilencio = 0
                                capturados.addAll(preRoll)
                                capturados.add(copia)
                                preRoll.clear()
                                // Pausa/baixa a música imediatamente assim que o usuário começa a falar!
                                withContext(Dispatchers.Main) {
                                    sintetizadorVoz.solicitarFocoParaConversa()
                                }
                            } else {
                                pisoRms = (pisoRms * 0.96 + rms * 0.04).coerceIn(130.0, 1200.0)
                                if (preRoll.size >= 20) preRoll.removeFirst()
                                preRoll.addLast(copia)
                                val decorrido = System.currentTimeMillis() - inicioMs
                                // Se o usuário não continuou a conversa após ~4.2s, devolve o foco e retoma a música!
                                if (!liberouMusicaPorInatividade && decorrido >= timeoutRetomarMusicaLiveMs) {
                                    liberouMusicaPorInatividade = true
                                    withContext(Dispatchers.Main) {
                                        sintetizadorVoz.liberarFocoParaRetomarMusica()
                                    }
                                }
                                if (!modoLiveAtivo && decorrido >= timeoutSemFalarMs) {
                                    break
                                }
                            }
                        } else {
                            capturados.add(copia)
                            if (rms >= limiarCont) {
                                framesVoz++
                                framesSilencio = 0
                            } else {
                                framesSilencio++
                            }
                            if (framesSilencio >= 28 || capturados.size >= 450) {
                                break
                            }
                        }
                    }

                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                    recorder = null

                    withContext(Dispatchers.Main) {
                        gravandoAudio = false
                        nivelVozNormalizado = 0.15f
                    }

                    if (detectouVoz && framesVoz >= 10) {
                        withContext(Dispatchers.Main) {
                            estadoAvatar = EstadoAnimacaoAvatar.PENSANDO
                            statusPill = "⚡ Ouvindo..."
                        }
                        val wav = gerarWavEmMemoria(capturados, sampleRate)
                        val texto = ClienteMuseApi.transcreverBytesAudioPrivado(
                            bytesAudio = wav,
                            nomeArquivo = "ev_live.wav",
                            mimeType = "audio/wav"
                        )?.trim().orEmpty()

                        withContext(Dispatchers.Main) {
                            if (texto.isNotBlank()) {
                                enviarPerguntaParaEv(texto)
                            } else if (modoLiveAtivo) {
                                statusPill = "🎧 Live disponível • Pode falar!"
                                delay(180L)
                                if (modoLiveAtivo) iniciarEscutaPassivaSemPararMusica()
                            } else {
                                estadoAvatar = EstadoAnimacaoAvatar.IDLE
                                statusPill = "Perguntar à $nomeAgente..."
                            }
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            if (modoLiveAtivo) {
                                statusPill = "🎧 Live disponível • Pode falar!"
                                delay(180L)
                                if (modoLiveAtivo) iniciarEscutaPassivaSemPararMusica()
                            } else {
                                estadoAvatar = EstadoAnimacaoAvatar.IDLE
                                statusPill = "Perguntar à $nomeAgente..."
                            }
                        }
                    }
                } catch (_: Exception) {
                    withContext(Dispatchers.Main) {
                        gravandoAudio = false
                        estadoAvatar = EstadoAnimacaoAvatar.IDLE
                        statusPill = "Perguntar à $nomeAgente..."
                    }
                } finally {
                    runCatching { recorder?.stop() }
                    runCatching { recorder?.release() }
                }
            }
        }
    }

    val launcherPermissaoMic = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedida ->
        if (concedida) {
            iniciarEscutaPassivaSemPararMusica()
        } else {
            mostrarCampoTeclado = true
            statusPill = "Digite sua mensagem para a $nomeAgente..."
        }
    }

    fun tocarBotaoMicrofone() {
        if (gravandoAudio) {
            gravandoAudio = false
            return
        }
        val temMic = ContextCompat.checkSelfPermission(
            contexto,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (temMic) {
            iniciarEscutaPassivaSemPararMusica()
        } else {
            launcherPermissaoMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun alternarModoLiveConversation() {
        val novoModo = !modoLiveAtivo
        modoLiveAtivo = novoModo
        if (novoModo) {
            sintetizadorVoz.parar()
            val temMic = ContextCompat.checkSelfPermission(
                contexto,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (temMic) {
                iniciarEscutaPassivaSemPararMusica()
            } else {
                launcherPermissaoMic.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            gravandoAudio = false
            jobCapturaVoz?.cancel()
            sintetizadorVoz.parar()
            estadoAvatar = EstadoAnimacaoAvatar.IDLE
            statusPill = "Perguntar à $nomeAgente..."
        }
    }

    LaunchedEffect(gatilhoSessao, comandoInicial) {
        if (!comandoInicial.isNullOrBlank()) {
            val cmd = comandoInicial
            aoConsumirComandoInicial()
            enviarPerguntaParaEv(cmd)
        } else {
            delay(140L)
            tocarBotaoMicrofone()
        }
    }

    val transicaoAurora = rememberInfiniteTransition(label = "aurora_ev")
    val pulsoAurora by transicaoAurora.animateFloat(
        initialValue = 0.24f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulso_aurora"
    )

    val corPrincipalAurora = when {
        estadoAvatar == EstadoAnimacaoAvatar.FALANDO -> Color(0xFFEC4899)
        modoLiveAtivo -> Color(0xFF10B981)
        escopoAtivo == EscopoMuse.PESSOAL -> Color(0xFF6366F1)
        else -> Color(0xFF14B8A6)
    }
    val intensidadeBorda = (pulsoAurora + nivelVozNormalizado * 0.35f).coerceIn(0.22f, 0.78f)
    val avatarExibido = if (escopoAtivo == EscopoMuse.PESSOAL) avatarPessoal else avatarFamilia

    val historicoRecente: List<MensagemMuse> = remember(transcricaoUsuario, respostaEv, escopoAtivo) {
        CacheConversaEv.obterConversas(familiaId, escopoAtivo, uidAtual).takeLast(6)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060911).copy(alpha = 0.24f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { aoFechar() }
    ) {
        // 1. GLOW AURORA COLORIDO NAS BORDAS INFERIOR E LATERAIS (estilo Gemini / Google Overlay!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.55f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF3B82F6).copy(alpha = intensidadeBorda * 0.28f),
                            corPrincipalAurora.copy(alpha = intensidadeBorda * 0.55f),
                            Color(0xFFF59E0B).copy(alpha = intensidadeBorda * 0.34f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(18.dp)
                .align(Alignment.CenterStart)
                .background(
                    Brush.horizontalGradient(
                        listOf(corPrincipalAurora.copy(alpha = intensidadeBorda * 0.5f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(18.dp)
                .align(Alignment.CenterEnd)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0xFF6366F1).copy(alpha = intensidadeBorda * 0.5f))
                    )
                )
        )

        // 2. BARRA SUPERIOR TRANSLÚCIDA: [ X ]        Ev        [ 🕒 ] [ ⋮ ]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .align(Alignment.TopCenter)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = aoFechar,
                shape = CircleShape,
                color = Color(0xFF1F242D).copy(alpha = 0.78f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Fechar Ev",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = nomeAgente,
                    color = Color.White,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
                if (modoLiveAtivo) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, Color(0xFF34D399))
                    ) {
                        Text(
                            text = "● LIVE",
                            color = Color(0xFFA7F3D0),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = { mostrarHistoricoRecente = !mostrarHistoricoRecente },
                    shape = CircleShape,
                    color = Color(0xFF1F242D).copy(alpha = 0.78f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = "Histórico da conversa",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Box {
                    Surface(
                        onClick = { mostrarMenuOpcoes = true },
                        shape = CircleShape,
                        color = Color(0xFF1F242D).copy(alpha = 0.78f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Opções da Ev",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = mostrarMenuOpcoes,
                        onDismissRequest = { mostrarMenuOpcoes = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("💬 Abrir Central Completa da Ev") },
                            onClick = {
                                mostrarMenuOpcoes = false
                                aoAbrirRotaApp("muse")
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (escopoAtivo == EscopoMuse.FAMILIA) "👤 Mudar para Modo Pessoal 🔒"
                                    else "🏠 Mudar para Modo Família"
                                )
                            },
                            onClick = {
                                mostrarMenuOpcoes = false
                                escopoAtivo = if (escopoAtivo == EscopoMuse.FAMILIA) EscopoMuse.PESSOAL else EscopoMuse.FAMILIA
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (prefs.pausarMusicaDuranteConversa) "🎵 Música: Pausar e Retomar (Ativo)"
                                    else "🔉 Música: Apenas Baixar Volume"
                                )
                            },
                            onClick = {
                                mostrarMenuOpcoes = false
                                PreferenciasAssistenteEv.definirPausarMusicaDuranteConversa(
                                    contexto,
                                    !prefs.pausarMusicaDuranteConversa
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("🔗 Vínculos de Contas (Google & Serviços)") },
                            onClick = {
                                mostrarMenuOpcoes = false
                                aoAbrirRotaApp("vinculos_contas")
                            }
                        )
                        HorizontalDivider()
                        SintetizadorVozEv.CATALOGO_VOZES.forEach { perfil ->
                            val selecionada = prefs.vozEvId == perfil.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${perfil.emoji} Voz ${perfil.nome} (${perfil.subtitulo})" +
                                            if (selecionada) " ✓" else ""
                                    )
                                },
                                onClick = {
                                    mostrarMenuOpcoes = false
                                    PreferenciasAssistenteEv.definirVozEv(contexto, perfil.id)
                                    sintetizadorVoz.falar(perfil.frasePrevia, perfil.id)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 3. ZONA INFERIOR: BALÕES DE CONVERSA AO VIVO + PÍLULA PRETA FLUTUANTE
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { },
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(visible = mostrarHistoricoRecente && historicoRecente.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xFF111318).copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .padding(14.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "🕒 Conversa Recente com a $nomeAgente",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Abrir tudo →",
                                color = Color(0xFF34D399),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { aoAbrirRotaApp("muse") }
                            )
                        }
                        historicoRecente.forEach { msg ->
                            val ehUser = msg.papel == "user"
                            Text(
                                text = (if (ehUser) "Você: " else "🌸 $nomeAgente: ") + msg.conteudo,
                                color = if (ehUser) Color(0xFF93C5FD) else Color.White.copy(alpha = 0.92f),
                                fontSize = 12.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = transcricaoUsuario.isNotBlank() || respostaEv.isNotBlank() || modoLiveAtivo
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF111318).copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, corPrincipalAurora.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (modoLiveAtivo) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OndasVozLive(
                                        ativo = gravandoAudio || estadoAvatar == EstadoAnimacaoAvatar.FALANDO,
                                        nivel = nivelVozNormalizado,
                                        cor = corPrincipalAurora
                                    )
                                    Text(
                                        text = when {
                                            estadoAvatar == EstadoAnimacaoAvatar.FALANDO -> "🌸 $nomeAgente falando (toque p/ falar)"
                                            estadoAvatar == EstadoAnimacaoAvatar.PENSANDO -> "✨ $nomeAgente pensando..."
                                            gravandoAudio -> "🎧 Conversa Direta • Pode falar!"
                                            else -> "🎧 Conversa Direta pronta"
                                        },
                                        color = Color(0xFFA7F3D0),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                if (estadoAvatar == EstadoAnimacaoAvatar.FALANDO) {
                                    TextButton(
                                        onClick = {
                                            sintetizadorVoz.parar()
                                            iniciarEscutaPassivaSemPararMusica()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Falar agora", color = Color(0xFFFBBF24), fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        if (transcricaoUsuario.isNotBlank()) {
                            Text(
                                text = "\"$transcricaoUsuario\"",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (respostaEv.isNotBlank()) {
                            Text(
                                text = respostaEv,
                                color = Color.White,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                modifier = Modifier
                                    .heightIn(max = 190.dp)
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = mostrarAtalhosCasa) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "📧 Meus e-mails" to "Ev, verifica como estão meus e-mails recentes hoje",
                        "💡 Apagar luzes" to "Desliga a luz",
                        "🛋️ Luz da Sala" to "Liga a luz da sala",
                        "❄️ Desligar Ar" to "Desliga o ar-condicionado",
                        "📅 Agenda de hoje" to "Quais são os compromissos da família hoje?",
                        "💰 Resumo gastos" to "Qual o resumo financeiro deste mês?"
                    ).forEach { (rotulo, comando) ->
                        Surface(
                            onClick = {
                                mostrarAtalhosCasa = false
                                enviarPerguntaParaEv(comando)
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF181B22).copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = rotulo,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = mostrarCampoTeclado) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF111318).copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = textoDigitado,
                            onValueChange = { textoDigitado = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text("Digite para a $nomeAgente...", color = Color.White.copy(alpha = 0.5f))
                            },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                        FilledIconButton(
                            onClick = {
                                mostrarCampoTeclado = false
                                enviarPerguntaParaEv(textoDigitado)
                            },
                            enabled = textoDigitado.isNotBlank(),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = corPrincipalAurora,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar")
                        }
                    }
                }
            }

            // 4. BARRA PÍLULA INFERIOR ESTILO GOOGLE/GEMINI OVERLAY:
            // [ (Avatar Ev)  Perguntar à Ev...      🎙️ ]   ( 🎧 Live )   ( 🏠 )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(36.dp),
                    color = Color(0xFF111318),
                    shadowElevation = 18.dp,
                    border = BorderStroke(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            listOf(
                                corPrincipalAurora.copy(alpha = 0.55f),
                                Color.White.copy(alpha = 0.14f),
                                Color(0xFF6366F1).copy(alpha = 0.45f)
                            )
                        )
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(64.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(corPrincipalAurora.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            AvatarMuseAnimado(
                                config = avatarExibido,
                                estado = estadoAvatar,
                                tamanho = 36.dp
                            )
                        }

                        Text(
                            text = statusPill,
                            color = if (gravandoAudio || estadoAvatar == EstadoAnimacaoAvatar.FALANDO) {
                                Color.White
                            } else {
                                Color.White.copy(alpha = 0.70f)
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { mostrarCampoTeclado = !mostrarCampoTeclado }
                        )

                        IconButton(onClick = { tocarBotaoMicrofone() }) {
                            Icon(
                                imageVector = if (gravandoAudio) Icons.Default.GraphicEq else Icons.Default.Mic,
                                contentDescription = "Falar com a Ev",
                                tint = if (gravandoAudio) Color(0xFF34D399) else Color.White,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    }
                }

                // Botão Circular 1: LIVE CONVERSATION (Conversa Direta Contínua!)
                Surface(
                    onClick = { alternarModoLiveConversation() },
                    shape = CircleShape,
                    color = if (modoLiveAtivo) corPrincipalAurora else Color(0xFF181B20),
                    shadowElevation = 14.dp,
                    border = BorderStroke(
                        1.dp,
                        if (modoLiveAtivo) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (modoLiveAtivo) Icons.Default.RecordVoiceOver else Icons.Default.AutoAwesome,
                            contentDescription = "Live Conversation Direta com a Ev",
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }

                // Botão Circular 2: Ações Rápidas da Casa
                Surface(
                    onClick = { mostrarAtalhosCasa = !mostrarAtalhosCasa },
                    shape = CircleShape,
                    color = if (mostrarAtalhosCasa) Color(0xFF2563EB) else Color(0xFF181B20),
                    shadowElevation = 14.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = "Ações rápidas da casa",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OndasVozLive(
    ativo: Boolean,
    nivel: Float,
    cor: Color
) {
    val multiplicadores = listOf(0.55f, 1.0f, 0.75f, 0.9f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.height(20.dp)
    ) {
        multiplicadores.forEach { mult ->
            val alturaDp = if (ativo) {
                (6f + (nivel * 14f * mult)).coerceIn(5f, 20f).dp
            } else {
                6.dp
            }
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(alturaDp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(cor)
            )
        }
    }
}

private fun gerarWavEmMemoria(frames: List<ShortArray>, sampleRate: Int): ByteArray {
    val totalShorts = frames.sumOf { it.size }
    val pcmBytesLen = totalShorts * 2
    val out = ByteArrayOutputStream(44 + pcmBytesLen)

    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(36 + pcmBytesLen)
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
        putInt(pcmBytesLen)
    }
    out.write(header.array())

    val buf = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
    for (frame in frames) {
        val bytesLen = frame.size * 2
        val bb = if (bytesLen <= buf.capacity()) {
            buf.clear()
            buf
        } else {
            ByteBuffer.allocate(bytesLen).order(ByteOrder.LITTLE_ENDIAN)
        }
        for (s in frame) bb.putShort(s)
        out.write(bb.array(), 0, bytesLen)
    }
    return out.toByteArray()
}
