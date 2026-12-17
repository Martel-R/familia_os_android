package br.com.raevan.familialm.apresentacao.assistente

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import br.com.raevan.familialm.nucleo.di.ProvedorDependencias
import br.com.raevan.familialm.nucleo.seguranca.GerenciadorChaveZeroKnowledge
import br.com.raevan.familialm.nucleo.tema.TemaHomeHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Overlay Flutuante Transparente da Ev (estilo Gemini / Bixby) que sobe sobre qualquer aplicativo
 * ao segurar o Botão Power, usar gesto de canto, apertar o fone Bluetooth, tocar no Bloco Rápido,
 * tocar no Widget ou dizer "Oi Ev" / "Ei Ev".
 */
class EvAssistActivity : ComponentActivity() {

    private val gatilhoNovaIntent = mutableStateOf(0L)
    private val comandoInicialState = mutableStateOf<String?>(null)
    private val escopoForcadoState = mutableStateOf<EscopoMuse?>(null)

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

        extrairExtrasIntent(intent)

        setContent {
            TemaHomeHub {
                OverlayFlutuanteEv(
                    gatilhoSessao = gatilhoNovaIntent.value,
                    comandoInicial = comandoInicialState.value,
                    escopoForcado = escopoForcadoState.value,
                    aoConsumirComandoInicial = { comandoInicialState.value = null },
                    aoFechar = { finish() },
                    aoAbrirAppCompleto = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                putExtra("EXTRA_ABRIR_ABA", "muse")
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
        extrairExtrasIntent(intent)
        gatilhoNovaIntent.value = System.currentTimeMillis()
    }

    private fun extrairExtrasIntent(intent: Intent?) {
        val cmd = intent?.getStringExtra(EXTRA_COMANDO_INICIAL)?.trim()?.takeIf { it.isNotBlank() }
        comandoInicialState.value = cmd
        val escStr = intent?.getStringExtra(EXTRA_ESCOPO_INICIAL)
        escopoForcadoState.value = escStr?.let { EscopoMuse.deValor(it) }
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
    }
}

@Composable
private fun OverlayFlutuanteEv(
    gatilhoSessao: Long,
    comandoInicial: String?,
    escopoForcado: EscopoMuse?,
    aoConsumirComandoInicial: () -> Unit,
    aoFechar: () -> Unit,
    aoAbrirAppCompleto: () -> Unit
) {
    val contexto = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by PreferenciasAssistenteEv.estado.collectAsState()

    var escopoAtivo by remember(escopoForcado) {
        mutableStateOf(escopoForcado ?: prefs.escopoPadrao)
    }
    var estadoAvatar by remember { mutableStateOf(EstadoAnimacaoAvatar.IDLE) }
    var avatarFamilia by remember { mutableStateOf(ConfigAvatarMuse.PADRAO_FAMILIA) }
    var avatarPessoal by remember { mutableStateOf(ConfigAvatarMuse.PADRAO_PESSOAL) }
    var nomeAgente by remember { mutableStateOf("Ev") }

    var textoDigitado by remember { mutableStateOf("") }
    var transcricaoUsuario by remember { mutableStateOf("") }
    var respostaEv by remember { mutableStateOf("Olá! Sou a Ev. Como posso ajudar agora?") }
    var statusSubtitulo by remember { mutableStateOf("🛡️ Enclave AES-256-GCM pronto") }
    var gravandoWhisper by remember { mutableStateOf(false) }
    var escutandoSttNativo by remember { mutableStateOf(false) }

    var recorderRef by remember { mutableStateOf<MediaRecorder?>(null) }
    var arquivoAudioRef by remember { mutableStateOf<File?>(null) }
    var jobGravacaoVad by remember { mutableStateOf<Job?>(null) }
    var sttRef by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var ttsRef by remember { mutableStateOf<TextToSpeech?>(null) }

    val familiaId = remember {
        runCatching { GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva() }
            .getOrDefault(GerenciadorSessao.DEFAULT_FAMILIA_ID)
    }

    // Carrega visual personalizado do avatar da Ev em background
    LaunchedEffect(familiaId, escopoAtivo) {
        runCatching {
            val uid = runCatching { GerenciadorSessao.obterInstancia().obterUsuarioIdAtivo().takeIf { it.isNotBlank() } }.getOrNull()
            val visao = ClienteMuseApi.obterOverviewCompleto(
                familiaId = familiaId,
                usuarioId = uid,
                escopo = escopoAtivo
            )
            avatarFamilia = visao.config.avatarFamilia
            avatarPessoal = visao.config.avatarMusePessoal
            nomeAgente = if (escopoAtivo == EscopoMuse.PESSOAL) visao.config.nomeMusePessoal else visao.config.nomeAgenteFamilia
        }
    }

    // TTS Português-BR para resposta falada imediata
    DisposableEffect(contexto) {
        var instTts: TextToSpeech? = null
        instTts = TextToSpeech(contexto) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instTts?.language = Locale("pt", "BR")
                instTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        estadoAvatar = EstadoAnimacaoAvatar.FALANDO
                        statusSubtitulo = "🔊 Respondendo em voz alta..."
                    }

                    override fun onDone(utteranceId: String?) {
                        estadoAvatar = EstadoAnimacaoAvatar.IDLE
                        statusSubtitulo = "✅ Pronto • Toque no microfone para continuar"
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        estadoAvatar = EstadoAnimacaoAvatar.IDLE
                    }
                })
            }
        }
        ttsRef = instTts

        onDispose {
            jobGravacaoVad?.cancel()
            runCatching { recorderRef?.stop() }
            runCatching { recorderRef?.release() }
            runCatching { arquivoAudioRef?.delete() }
            runCatching { sttRef?.destroy() }
            instTts.stop()
            instTts.shutdown()
        }
    }

    fun enviarPerguntaParaEv(pergunta: String) {
        val limpa = pergunta.trim()
        if (limpa.isBlank()) {
            estadoAvatar = EstadoAnimacaoAvatar.IDLE
            statusSubtitulo = "Toque no microfone para falar com a Ev"
            return
        }
        transcricaoUsuario = limpa
        textoDigitado = ""
        estadoAvatar = EstadoAnimacaoAvatar.PENSANDO
        statusSubtitulo = "✨ Pensando na sua resposta..."
        ttsRef?.stop()

        scope.launch {
            val gs = runCatching { GerenciadorSessao.obterInstancia() }.getOrNull()
            val uid = gs?.obterUsuarioIdAtivo()?.takeIf { it.isNotBlank() }
            val unome = gs?.obterUsuarioNomeAtivo()?.takeIf { it.isNotBlank() } ?: "Família"
            val uperfil = gs?.obterUsuarioPerfilAtivo()?.takeIf { it.isNotBlank() } ?: "pai_admin"

            CacheConversaEv.adicionarMensagem(
                familiaId = familiaId,
                escopo = escopoAtivo,
                usuarioId = uid,
                mensagem = MensagemMuse(
                    id = "u-${System.currentTimeMillis()}",
                    escopo = escopoAtivo.valorApi,
                    superficie = "assistente_android_voz",
                    papel = "user",
                    conteudo = limpa
                )
            )

            val resp = ClienteMuseApi.conversarComMuse(
                mensagem = limpa,
                familiaId = familiaId,
                usuarioId = uid,
                usuarioNome = unome,
                usuarioPerfil = uperfil,
                escopo = escopoAtivo,
                superficie = "assistente_android_voz"
            )
            respostaEv = resp.resposta
            statusSubtitulo = "🔒 Resposta protegida da $nomeAgente"

            CacheConversaEv.adicionarMensagem(
                familiaId = familiaId,
                escopo = escopoAtivo,
                usuarioId = uid,
                mensagem = MensagemMuse(
                    id = "a-${System.currentTimeMillis()}",
                    escopo = escopoAtivo.valorApi,
                    superficie = "assistente_android_voz",
                    papel = "assistant",
                    conteudo = resp.resposta,
                    provedorIa = resp.provedorIa,
                    piiMascarado = resp.piiMascarado
                )
            )

            if (prefs.responderPorVoz && resp.resposta.isNotBlank()) {
                estadoAvatar = EstadoAnimacaoAvatar.FALANDO
                ttsRef?.speak(
                    resp.resposta,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "ev_overlay_${System.currentTimeMillis()}"
                )
            } else {
                estadoAvatar = EstadoAnimacaoAvatar.COMEMORANDO
                delay(1400L)
                estadoAvatar = EstadoAnimacaoAvatar.IDLE
            }
        }
    }

    fun iniciarFallbackSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(contexto)) {
            estadoAvatar = EstadoAnimacaoAvatar.IDLE
            statusSubtitulo = "Digite seu comando abaixo para a Ev"
            return
        }
        runCatching { sttRef?.destroy() }
        escutandoSttNativo = true
        estadoAvatar = EstadoAnimacaoAvatar.OUVINDO
        statusSubtitulo = "🎙️ Ouvindo você (STT Local)..."

        val rec = SpeechRecognizer.createSpeechRecognizer(contexto)
        sttRef = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                escutandoSttNativo = false
            }

            override fun onError(error: Int) {
                escutandoSttNativo = false
                estadoAvatar = EstadoAnimacaoAvatar.IDLE
                statusSubtitulo = "Não ouvi nada • Toque no microfone para falar"
            }

            override fun onResults(results: Bundle?) {
                escutandoSttNativo = false
                val falado = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                enviarPerguntaParaEv(falado)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val parcial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (parcial.isNotBlank()) {
                    transcricaoUsuario = parcial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intentStt = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { rec.startListening(intentStt) }.onFailure {
            escutandoSttNativo = false
            estadoAvatar = EstadoAnimacaoAvatar.IDLE
        }
    }

    fun finalizarGravacaoWhisperETranscrever() {
        if (!gravandoWhisper) return
        gravandoWhisper = false
        jobGravacaoVad?.cancel()
        val rec = recorderRef
        val arq = arquivoAudioRef
        recorderRef = null

        runCatching { rec?.stop() }
        runCatching { rec?.release() }

        if (arq == null || !arq.exists() || arq.length() < 400L) {
            runCatching { arq?.delete() }
            iniciarFallbackSpeechRecognizer()
            return
        }

        estadoAvatar = EstadoAnimacaoAvatar.PENSANDO
        statusSubtitulo = "⚡ Transcrevendo no Faster-Whisper GPU Privado..."
        scope.launch {
            val textoWhisper = ClienteMuseApi.transcreverAudioPrivado(arq, "audio/mp4")
            runCatching { arq.delete() }
            if (!textoWhisper.isNullOrBlank()) {
                enviarPerguntaParaEv(textoWhisper)
            } else {
                // Fallback transparente caso o servidor Whisper esteja inacessível
                iniciarFallbackSpeechRecognizer()
            }
        }
    }

    fun iniciarCapturaVozInteligente() {
        ttsRef?.stop()
        if (!prefs.preferirWhisperPrivado) {
            iniciarFallbackSpeechRecognizer()
            return
        }

        try {
            val arqTemp = File(contexto.cacheDir, "ev_voz_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(contexto)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(16000)
            mr.setAudioEncodingBitRate(32000)
            mr.setOutputFile(arqTemp.absolutePath)
            mr.prepare()
            mr.start()

            recorderRef = mr
            arquivoAudioRef = arqTemp
            gravandoWhisper = true
            estadoAvatar = EstadoAnimacaoAvatar.OUVINDO
            statusSubtitulo = "🎙️ Ouvindo você (Whisper Privado)... Pode falar!"

            // Detecção automática de fim de fala (VAD por amplitude)
            jobGravacaoVad?.cancel()
            jobGravacaoVad = scope.launch(Dispatchers.Main) {
                val inicioMs = System.currentTimeMillis()
                var detectouFala = false
                var ultimoSomMs = inicioMs

                while (isActive && gravandoWhisper) {
                    delay(150L)
                    val amp = runCatching { mr.maxAmplitude }.getOrDefault(0)
                    val agora = System.currentTimeMillis()
                    if (amp > 1400) {
                        detectouFala = true
                        ultimoSomMs = agora
                    }
                    // Se já falou e ficou 1.35s em silêncio, encerra e envia sozinho!
                    if (detectouFala && (agora - ultimoSomMs) >= 1350L) {
                        finalizarGravacaoWhisperETranscrever()
                        break
                    }
                    // Timeout máximo de segurança (9s com fala ou 5.5s em silêncio total)
                    if ((!detectouFala && agora - inicioMs >= 5500L) || (agora - inicioMs >= 9500L)) {
                        if (detectouFala) {
                            finalizarGravacaoWhisperETranscrever()
                        } else {
                            gravandoWhisper = false
                            runCatching { mr.stop() }
                            runCatching { mr.release() }
                            runCatching { arqTemp.delete() }
                            recorderRef = null
                            estadoAvatar = EstadoAnimacaoAvatar.IDLE
                            statusSubtitulo = "Toque no microfone quando quiser falar"
                        }
                        break
                    }
                }
            }
        } catch (_: Exception) {
            gravandoWhisper = false
            iniciarFallbackSpeechRecognizer()
        }
    }

    val launcherPermissaoMic = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedida ->
        if (concedida) {
            iniciarCapturaVozInteligente()
        } else {
            statusSubtitulo = "Permissão de microfone negada • Digite seu pedido abaixo"
        }
    }

    fun acionarOuPararMicrofone() {
        if (gravandoWhisper) {
            finalizarGravacaoWhisperETranscrever()
            return
        }
        if (escutandoSttNativo) {
            runCatching { sttRef?.stopListening() }
            escutandoSttNativo = false
            return
        }
        val temMic = ContextCompat.checkSelfPermission(
            contexto,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (temMic) {
            iniciarCapturaVozInteligente()
        } else {
            launcherPermissaoMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Ao abrir o overlay (ou receber nova intent "Oi Ev, desliga a luz"), executa na hora!
    LaunchedEffect(gatilhoSessao, comandoInicial) {
        if (!comandoInicial.isNullOrBlank()) {
            val cmd = comandoInicial
            aoConsumirComandoInicial()
            enviarPerguntaParaEv(cmd)
        } else {
            delay(180L)
            acionarOuPararMicrofone()
        }
    }

    val corDestaque = if (escopoAtivo == EscopoMuse.PESSOAL) Color(0xFF6366F1) else Color(0xFF10B981)
    val avatarExibido = if (escopoAtivo == EscopoMuse.PESSOAL) avatarPessoal else avatarFamilia

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { aoFechar() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp)
                .navigationBarsPadding()
                .imePadding()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { /* Mantém aberto ao clicar dentro do card */ },
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 12.dp,
            shadowElevation = 20.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                corDestaque.copy(alpha = 0.14f),
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Barra superior: Indicador + Chave Pessoal/Família + Abrir App + Fechar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = escopoAtivo == EscopoMuse.FAMILIA,
                            onClick = { escopoAtivo = EscopoMuse.FAMILIA },
                            label = { Text("🏠 Casa", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = escopoAtivo == EscopoMuse.PESSOAL,
                            onClick = { escopoAtivo = EscopoMuse.PESSOAL },
                            label = { Text("👤 Pessoal 🔒", fontSize = 12.sp) }
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = aoAbrirAppCompleto) {
                            Text("Abrir Ev", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = aoFechar) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar")
                        }
                    }
                }

                // Avatar vivo da Ev + Botão grande de Microfone Pulsante
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AvatarMuseAnimado(
                        config = avatarExibido,
                        estado = estadoAvatar,
                        tamanho = 76.dp
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$nomeAgente • Assistente da Casa",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = statusSubtitulo,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    FloatingActionButton(
                        onClick = { acionarOuPararMicrofone() },
                        shape = CircleShape,
                        containerColor = if (gravandoWhisper || escutandoSttNativo) Color(0xFFEF4444) else corDestaque,
                        contentColor = Color.White
                    ) {
                        Icon(
                            imageVector = if (gravandoWhisper || escutandoSttNativo) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = "Falar com a Ev"
                        )
                    }
                }

                // Transcrição do que o usuário acabou de dizer
                AnimatedVisibility(visible = transcricaoUsuario.isNotBlank()) {
                    Surface(
                        color = corDestaque.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "🗣️ \"$transcricaoUsuario\"",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Resposta da Ev
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = respostaEv,
                        modifier = Modifier.padding(14.dp),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }

                // Ações rápidas 1-toque (Casa Inteligente & Finanças)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { enviarPerguntaParaEv("Desliga a luz") },
                        label = { Text("💡 Desligar luz", fontSize = 12.sp) }
                    )
                    AssistChip(
                        onClick = { enviarPerguntaParaEv("Liga a luz da sala") },
                        label = { Text("🛋️ Luz da Sala", fontSize = 12.sp) }
                    )
                    AssistChip(
                        onClick = { enviarPerguntaParaEv("Desliga o ar-condicionado") },
                        label = { Text("❄️ Desligar Ar", fontSize = 12.sp) }
                    )
                    AssistChip(
                        onClick = { enviarPerguntaParaEv("Qual o resumo dos nossos gastos da semana?") },
                        label = { Text("💰 Gastos", fontSize = 12.sp) }
                    )
                }

                // Entrada rápida por texto (modo silencioso)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = textoDigitado,
                        onValueChange = { textoDigitado = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Ou digite para a Ev...", fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp)
                    )
                    FilledIconButton(
                        onClick = { enviarPerguntaParaEv(textoDigitado) },
                        enabled = textoDigitado.isNotBlank() && estadoAvatar != EstadoAnimacaoAvatar.PENSANDO
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar")
                    }
                }
            }
        }
    }
}
