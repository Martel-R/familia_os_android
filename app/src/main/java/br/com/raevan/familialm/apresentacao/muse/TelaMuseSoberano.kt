package br.com.raevan.familialm.apresentacao.muse

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity
import br.com.raevan.familialm.nucleo.assistente.EvQuickSettingsTileService
import br.com.raevan.familialm.nucleo.assistente.PreferenciasAssistenteEv
import br.com.raevan.familialm.nucleo.assistente.ServicoWakeWordEv
import br.com.raevan.familialm.nucleo.assistente.SintetizadorVozEv
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.*
import br.com.raevan.familialm.nucleo.seguranca.GerenciadorChaveZeroKnowledge
import br.com.raevan.familialm.nucleo.tema.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaMuseSoberano(
    viewModel: MuseViewModel,
    aoVoltar: (() -> Unit)? = null
) {
    val estado by viewModel.estado.collectAsState()
    val contexto = LocalContext.current
    val densidade = LocalDensity.current
    val tecladoVisivel = WindowInsets.ime.getBottom(densidade) > 0

    LaunchedEffect(Unit) {
        PreferenciasAssistenteEv.inicializar(contexto)
    }
    val prefsAssistente by PreferenciasAssistenteEv.estado.collectAsState()
    var temPermissaoMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    LaunchedEffect(temPermissaoMic, prefsAssistente.wakeWordManualAtivo) {
        if (temPermissaoMic && prefsAssistente.wakeWordManualAtivo && !prefsAssistente.servicoEscutaRodando) {
            ServicoWakeWordEv.iniciar(contexto)
        }
    }

    val launcherPermissaoMicRapida = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedida ->
        temPermissaoMic = concedida
        if (concedida) {
            PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
            ServicoWakeWordEv.iniciar(contexto)
            SintetizadorVozEv.tocarSinalAcionamentoOkEv()
            Toast.makeText(contexto, "✨ 'Ok Ev' ativado! Pode chamar a Ev por voz!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(contexto, "Permita o microfone para chamar a Ev dizendo 'Ok Ev'.", Toast.LENGTH_LONG).show()
        }
    }

    var responderPorVoz by remember { mutableStateOf(prefsAssistente.responderPorVoz) }
    var falandoAgora by remember { mutableStateOf(false) }
    var objetivoMissao by remember { mutableStateOf("") }
    var promptEspaco by remember { mutableStateOf("") }
    var usarE2eeEspaco by remember { mutableStateOf(false) }
    var senhaMestraInput by remember { mutableStateOf("") }
    var mostrarDetalhesTecnicosSeguranca by remember { mutableStateOf(false) }

    val sintetizadorVoz = remember(contexto) { SintetizadorVozEv(contexto) }

    DisposableEffect(sintetizadorVoz) {
        onDispose {
            sintetizadorVoz.encerrar()
        }
    }

    LaunchedEffect(estado.ultimaRespostaParaFalar, prefsAssistente.vozEvId) {
        val fala = estado.ultimaRespostaParaFalar
        if (!fala.isNullOrBlank() && responderPorVoz) {
            sintetizadorVoz.falar(
                texto = fala,
                vozId = prefsAssistente.vozEvId,
                aoIniciar = {
                    falandoAgora = true
                    viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.FALANDO)
                },
                aoConcluir = {
                    falandoAgora = false
                    viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                }
            )
            viewModel.consumirRespostaFala()
        }
    }

    val launcherVoz = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val falado = res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (falado.isNotBlank()) {
                viewModel.enviarMensagem(falado, superficie = "voz", falarAoResponder = true)
            } else {
                viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
            }
        } else {
            viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
        }
    }

    val cfg = estado.visao.config
    val ehPessoal = estado.escopo == EscopoMuse.PESSOAL
    val avatarAtivo = if (ehPessoal) cfg.avatarMusePessoal else cfg.avatarFamilia
    val nomeAtivo = if (ehPessoal) cfg.nomeMusePessoal else cfg.nomeAgenteFamilia
    val corDestaque = if (ehPessoal) IndigoEvPessoal else VerdeEsmeralda
    val corDestaqueSuave = if (ehPessoal) IndigoEvClaro else VerdeEsmeraldaClaro

    val familiaIdAtiva = remember {
        try { GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva() } catch (_: Throwable) { "" }
    }

    val iniciarFalaMicrofone: () -> Unit = {
        sintetizadorVoz.parar()
        falandoAgora = false
        contexto.startActivity(
            Intent(contexto, EvAssistActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EvAssistActivity.EXTRA_ESCOPO_INICIAL, estado.escopo.valorApi)
                putExtra(EvAssistActivity.EXTRA_INICIAR_MODO_LIVE, true)
            }
        )
    }

    val sugestoesAmigaveis = if (ehPessoal) {
        listOf(
            "📝 Anotar lembrete pessoal",
            "💡 Planejar minha semana",
            "🎯 Organizar minhas metas",
            "🧘 Dica rápida de bem-estar"
        )
    } else {
        listOf(
            "💡 Apagar a luz",
            "🏠 Como está a casa agora?",
            "💰 Resumo dos nossos gastos",
            "🛒 Ver lista de mercado",
            "📅 O que temos na agenda hoje?"
        )
    }

    val qtdPendentes = estado.visao.aprovacoes.size
    val rotuloOkEv = if (prefsAssistente.servicoEscutaRodando) "🟢 Ok Ev" else "🎙️ Ok Ev"
    val abas = listOf(
        "💬 Conversar",
        rotuloOkEv,
        "✨ Espaços",
        if (qtdPendentes > 0) "📋 Tarefas ($qtdPendentes)" else "📋 Tarefas",
        "🎨 Estilo & Voz"
    )
    val abaEfetiva = estado.abaSelecionada.coerceIn(0, abas.lastIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FundoClaro)
    ) {
        // CABEÇALHO CLARO, LEVE E ACOLHEDOR
        Surface(
            color = SuperficieClara,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (aoVoltar != null) {
                            IconButton(onClick = aoVoltar, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = TextoPrimarioClaro)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(corDestaqueSuave.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            AvatarMuseAnimado(
                                config = avatarAtivo,
                                estado = estado.estadoAvatar,
                                tamanho = 44.dp
                            )
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = nomeAtivo,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    color = TextoPrimarioClaro
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = corDestaqueSuave
                                ) {
                                    Text(
                                        text = if (ehPessoal) "Só Eu" else "Família",
                                        color = corDestaque,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = when (estado.estadoAvatar) {
                                    EstadoAnimacaoAvatar.OUVINDO -> "🎙️ Estou te ouvindo..."
                                    EstadoAnimacaoAvatar.PENSANDO -> "✨ Pensando na melhor resposta..."
                                    EstadoAnimacaoAvatar.FALANDO -> "🔊 Falando com você..."
                                    EstadoAnimacaoAvatar.COMEMORANDO -> "🎉 Tudo pronto!"
                                    EstadoAnimacaoAvatar.IDLE -> if (ehPessoal) "🔒 Conversa privada e criptografada" else "✨ Pronta para ajudar a casa e a família"
                                },
                                fontSize = 12.sp,
                                color = TextoSecundarioClaro
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (falandoAgora) {
                            FilledTonalButton(
                                onClick = {
                                    sintetizadorVoz.parar()
                                    falandoAgora = false
                                    viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color(0xFFFEE2E2),
                                    contentColor = VermelhoAlerta
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Parar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val novo = !responderPorVoz
                                    responderPorVoz = novo
                                    PreferenciasAssistenteEv.definirResponderPorVoz(contexto, novo)
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(SuperficieVarianteClara)
                            ) {
                                Icon(
                                    imageVector = if (responderPorVoz) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = "Alternar resposta por voz",
                                    tint = if (responderPorVoz) corDestaque else TextoSecundarioClaro,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Chave Seletora Compacta: Casa | Só Eu
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(SuperficieVarianteClara)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(EscopoMuse.FAMILIA to "🏠 Casa", EscopoMuse.PESSOAL to "👤 Só Eu").forEach { (esc, rotulo) ->
                                val sel = estado.escopo == esc
                                val corSel = if (esc == EscopoMuse.PESSOAL) IndigoEvPessoal else VerdeEsmeralda
                                Surface(
                                    onClick = { viewModel.alternarEscopo(esc) },
                                    shape = RoundedCornerShape(50),
                                    color = if (sel) corSel else Color.Transparent
                                ) {
                                    Text(
                                        text = rotulo,
                                        color = if (sel) Color.White else TextoSecundarioClaro,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Pílulas de Navegação Claras e Amigáveis (recolhe durante digitação para ampliar o chat)
                if (!(tecladoVisivel && abaEfetiva == 0)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Botão direto para Live Conversation (Conversa Direta Contínua!)
                        Surface(
                            onClick = { iniciarFalaMicrofone() },
                            shape = RoundedCornerShape(50),
                            color = corDestaque,
                            shadowElevation = 2.dp
                        ) {
                            Text(
                                text = "🎧 Live",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }

                        abas.forEachIndexed { idx, rotulo ->
                            val selecionada = abaEfetiva == idx
                            Surface(
                                onClick = { viewModel.selecionarAba(idx) },
                                shape = RoundedCornerShape(50),
                                color = if (selecionada) corDestaqueSuave else FundoClaro,
                                border = BorderStroke(
                                    1.dp,
                                    if (selecionada) corDestaque.copy(alpha = 0.45f) else BordaClara
                                )
                            ) {
                                Text(
                                    text = rotulo,
                                    color = if (selecionada) corDestaque else TextoSecundarioClaro,
                                    fontWeight = if (selecionada) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Atalho de 1 toque caso o microfone ainda não tenha sido liberado para o "Ok Ev"
        if (!temPermissaoMic && !tecladoVisivel && abaEfetiva == 0) {
            Surface(
                onClick = { launcherPermissaoMicRapida.launch(Manifest.permission.RECORD_AUDIO) },
                color = corDestaqueSuave.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, corDestaque.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "🎙️ Ativar \"Ok Ev\" por voz • Toque para permitir microfone",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = corDestaque,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Ativar", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = corDestaque)
                }
            }
        } else if (temPermissaoMic && !Settings.canDrawOverlays(contexto) && !tecladoVisivel && abaEfetiva == 0) {
            Surface(
                onClick = {
                    runCatching {
                        contexto.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${contexto.packageName}")
                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        )
                    }
                },
                color = corDestaqueSuave.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, corDestaque.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "🪟 Abrir Tela Live da Ev fora do App • Toque para permitir sobreposição",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = corDestaque,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Liberar", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = corDestaque)
                }
            }
        }

        // Feedback amigável em banner claro
        estado.mensagemFeedback?.let { msg ->
            Surface(
                color = corDestaqueSuave.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, corDestaque.copy(alpha = 0.3f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(msg, fontSize = 12.sp, color = TextoPrimarioClaro, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.limparFeedback() }) {
                        Text("Fechar", color = corDestaque, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        when (abaEfetiva) {
            0 -> {
                // ABA 0: CONVERSA AMIGÁVEL & PERSISTENTE
                val listState = rememberLazyListState()
                LaunchedEffect(estado.visao.conversas.size, estado.enviando, tecladoVisivel) {
                    val totalItens = estado.visao.conversas.size + (if (estado.enviando) 2 else 1)
                    if (estado.visao.conversas.isNotEmpty()) {
                        runCatching { listState.animateScrollToItem((totalItens - 1).coerceAtLeast(0)) }
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp)
                    ) {
                        if (estado.visao.conversas.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = SuperficieClara,
                                    border = BorderStroke(1.dp, BordaClara),
                                    shadowElevation = 1.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(corDestaqueSuave.copy(alpha = 0.35f), SuperficieClara)
                                                )
                                            )
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AvatarMuseAnimado(
                                            config = avatarAtivo,
                                            estado = estado.estadoAvatar,
                                            tamanho = 84.dp
                                        )
                                        Text(
                                            text = "Olá! Eu sou a $nomeAtivo 👋",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 18.sp,
                                            color = TextoPrimarioClaro
                                        )
                                        Text(
                                            text = if (ehPessoal) {
                                                "Este é o seu espaço pessoal e criptografado. Só você tem acesso ao que conversarmos aqui."
                                            } else {
                                                "Posso apagar ou acender as luzes da casa, registrar gastos, organizar compras e cuidar da agenda da família!"
                                            },
                                            fontSize = 13.sp,
                                            color = TextoSecundarioClaro,
                                            lineHeight = 19.sp
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(sugestoesAmigaveis) { sugestao ->
                                    Surface(
                                        onClick = {
                                            val limpo = sugestao.substringAfter(" ").ifBlank { sugestao }
                                            viewModel.enviarMensagem(limpo, superficie = "android", falarAoResponder = false)
                                        },
                                        shape = RoundedCornerShape(50),
                                        color = SuperficieClara,
                                        border = BorderStroke(1.dp, BordaClara),
                                        shadowElevation = 1.dp
                                    ) {
                                        Text(
                                            text = sugestao,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextoPrimarioClaro,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }

                        items(estado.visao.conversas, key = { it.id }) { msg ->
                            val ehUser = msg.papel == "user"
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = if (ehUser) Alignment.End else Alignment.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 20.dp,
                                        topEnd = 20.dp,
                                        bottomStart = if (ehUser) 20.dp else 4.dp,
                                        bottomEnd = if (ehUser) 4.dp else 20.dp
                                    ),
                                    color = if (ehUser) corDestaque else SuperficieClara,
                                    border = if (ehUser) null else BorderStroke(1.dp, BordaClara),
                                    shadowElevation = 1.dp,
                                    modifier = Modifier.widthIn(max = 315.dp)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                                        Text(
                                            text = msg.conteudo,
                                            color = if (ehUser) Color.White else TextoPrimarioClaro,
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp
                                        )
                                        if (!ehUser) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "🔒 Conversa protegida",
                                                fontSize = 10.sp,
                                                color = TextoSecundarioClaro.copy(alpha = 0.75f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (estado.enviando) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = SuperficieClara,
                                    border = BorderStroke(1.dp, BordaClara)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = corDestaque
                                        )
                                        Text(
                                            text = "$nomeAtivo está escrevendo...",
                                            fontSize = 13.sp,
                                            color = TextoSecundarioClaro,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // BARRA INFERIOR DE CONVERSA EM TEMA CLARO (Rascunho Persistente + Microfone + Enviar)
                    Surface(
                        color = SuperficieClara,
                        shadowElevation = 6.dp
                    ) {
                        Column {
                            HorizontalDivider(thickness = 1.dp, color = BordaClara)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = iniciarFalaMicrofone,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = corDestaqueSuave,
                                        contentColor = corDestaque
                                    ),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = "Falar por voz")
                                }

                                OutlinedTextField(
                                    value = estado.rascunhoMensagem,
                                    onValueChange = { viewModel.atualizarRascunho(it) },
                                    placeholder = {
                                        Text(
                                            text = if (ehPessoal) "Escreva algo privado para a $nomeAtivo..."
                                            else "Peça luzes, contas, mercado ou agenda...",
                                            fontSize = 13.sp,
                                            color = TextoSecundarioClaro
                                        )
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = FundoClaro,
                                        unfocusedContainerColor = FundoClaro,
                                        focusedBorderColor = corDestaque,
                                        unfocusedBorderColor = BordaClara,
                                        focusedTextColor = TextoPrimarioClaro,
                                        unfocusedTextColor = TextoPrimarioClaro
                                    ),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 3
                                )

                                FilledIconButton(
                                    onClick = {
                                        val texto = estado.rascunhoMensagem
                                        viewModel.enviarMensagem(
                                            texto = texto,
                                            superficie = "android",
                                            falarAoResponder = responderPorVoz
                                        )
                                    },
                                    enabled = estado.rascunhoMensagem.isNotBlank() && !estado.enviando,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = corDestaque,
                                        contentColor = Color.White,
                                        disabledContainerColor = SuperficieVarianteClara,
                                        disabledContentColor = TextoSecundarioClaro.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar")
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                PainelConfiguracaoAssistenteEv(corDestaque = corDestaque)
            }

            2 -> {
                // ABA 2: ESPAÇOS DA FAMÍLIA (QUADROS ORGANIZADOS)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    item {
                        CartaoClaroEv {
                            Text("✨ Criar Novo Espaço", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextoPrimarioClaro)
                            Text(
                                "Peça para a $nomeAtivo montar um quadro organizado com checklist (viagens, festas, compras ou metas).",
                                fontSize = 13.sp,
                                color = TextoSecundarioClaro
                            )
                            OutlinedTextField(
                                value = promptEspaco,
                                onValueChange = { promptEspaco = it },
                                placeholder = { Text("Ex: Viagem de férias em família até R$ 3.500") },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { usarE2eeEspaco = !usarE2eeEspaco }
                            ) {
                                Checkbox(
                                    checked = usarE2eeEspaco,
                                    onCheckedChange = { usarE2eeEspaco = it },
                                    colors = CheckboxDefaults.colors(checkedColor = corDestaque)
                                )
                                Text("🔒 Trancar com a Senha Secreta da Família", fontSize = 13.sp, color = TextoPrimarioClaro)
                            }
                            Button(
                                onClick = {
                                    viewModel.criarEspaco(promptEspaco, usarE2eeEspaco)
                                    promptEspaco = ""
                                },
                                enabled = promptEspaco.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = corDestaque),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Criar Espaço com a $nomeAtivo", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (estado.visao.espacos.isEmpty()) {
                        item {
                            Text(
                                "Nenhum espaço criado ainda. Experimente criar o primeiro acima!",
                                fontSize = 13.sp,
                                color = TextoSecundarioClaro,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    items(estado.visao.espacos) { sp ->
                        CartaoClaroEv {
                            Text("${sp.icone} ${sp.titulo}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextoPrimarioClaro)
                            if (sp.criptografadoE2ee && !sp.conteudoE2ee.isNullOrBlank()) {
                                val dec = GerenciadorChaveZeroKnowledge.descriptografarSeNecessario(
                                    sp.conteudoE2ee,
                                    familiaIdAtiva
                                )
                                Text(
                                    text = if (dec.startsWith("enc:v1:")) "🔒 Protegido com Senha Secreta. Destranque na aba Estilo & Privacidade."
                                    else "🔓 $dec",
                                    fontSize = 13.sp,
                                    color = TextoSecundarioClaro
                                )
                            } else {
                                sp.checklist.forEach { item ->
                                    Text(
                                        text = "${if (item.concluido) "✅" else "⬜"} ${item.texto}",
                                        fontSize = 13.sp,
                                        color = TextoPrimarioClaro
                                    )
                                }
                                if (sp.notasTexto.isNotBlank()) {
                                    Text(sp.notasTexto, fontSize = 12.sp, color = TextoSecundarioClaro)
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                // ABA 3: TAREFAS & APROVAÇÕES DA EV
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    if (estado.visao.aprovacoes.isNotEmpty()) {
                        item {
                            Text(
                                "✅ Aguardando sua confirmação (${estado.visao.aprovacoes.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = TextoPrimarioClaro
                            )
                        }
                        items(estado.visao.aprovacoes) { ap ->
                            CartaoClaroEv {
                                Text(ap.tituloAcao, fontWeight = FontWeight.Bold, color = TextoPrimarioClaro)
                                Text(ap.descricaoImpacto, fontSize = 13.sp, color = TextoSecundarioClaro)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { viewModel.decidirAprovacao(ap.id, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Confirmar")
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.decidirAprovacao(ap.id, false) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Cancelar")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        CartaoClaroEv {
                            Text("🚀 Pedir Tarefa Completa para a $nomeAtivo", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextoPrimarioClaro)
                            Text(
                                "A $nomeAtivo analisa os dados da família em segundo plano e entrega um plano pronto para vocês.",
                                fontSize = 13.sp,
                                color = TextoSecundarioClaro
                            )
                            OutlinedTextField(
                                value = objetivoMissao,
                                onValueChange = { objetivoMissao = it },
                                placeholder = { Text("Ex: Revisar nossas despesas e sugerir economia") },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    viewModel.criarMissao(objetivoMissao)
                                    objetivoMissao = ""
                                },
                                enabled = objetivoMissao.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = corDestaque),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Iniciar Tarefa", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    items(estado.visao.missoes) { m ->
                        CartaoClaroEv {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(m.titulo, fontWeight = FontWeight.Bold, color = TextoPrimarioClaro, modifier = Modifier.weight(1f))
                                Surface(shape = RoundedCornerShape(50), color = corDestaqueSuave) {
                                    Text(
                                        m.status,
                                        color = corDestaque,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            m.resultadoFinal?.let {
                                Text(it, fontSize = 13.sp, color = TextoSecundarioClaro, lineHeight = 19.sp)
                            }
                        }
                    }
                }
            }

            4 -> {
                // ABA 4: ESTILO DO MASCOTE, MEMÓRIAS & PRIVACIDADE AMIGÁVEL
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    item {
                        SeletorVozFofinhaEv(
                            vozSelecionadaId = prefsAssistente.vozEvId,
                            corDestaque = corDestaque,
                            corDestaqueSuave = corDestaqueSuave,
                            aoEscolherEPalarPrevia = { perfil ->
                                PreferenciasAssistenteEv.definirVozEv(contexto, perfil.id)
                                sintetizadorVoz.falar(
                                    texto = perfil.frasePrevia,
                                    vozId = perfil.id,
                                    aoIniciar = {
                                        falandoAgora = true
                                        viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.FALANDO)
                                    },
                                    aoConcluir = {
                                        falandoAgora = false
                                        viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                                    }
                                )
                            }
                        )
                    }

                    item {
                        PersonalizadorAvatarMuse(
                            escopo = estado.escopo,
                            nomeAtual = nomeAtivo,
                            avatarAtual = avatarAtivo,
                            salvando = estado.salvandoConfig,
                            aoSalvar = { novoNome, novoAvatar ->
                                viewModel.salvarAvatarPersonalizado(novoNome, novoAvatar)
                            }
                        )
                    }

                    item {
                        CartaoClaroEv {
                            Text(
                                "🧠 O que a $nomeAtivo lembra (${if (ehPessoal) "Só Você" else "Família"})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = TextoPrimarioClaro
                            )
                            if (estado.visao.memorias.isEmpty()) {
                                Text(
                                    "Ainda não há memórias salvas neste perfil. Conforme vocês conversam, preferências importantes aparecem aqui e você pode apagar qualquer uma com 1 toque.",
                                    fontSize = 13.sp,
                                    color = TextoSecundarioClaro
                                )
                            } else {
                                estado.visao.memorias.forEach { m ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = FundoClaro,
                                        border = BorderStroke(1.dp, BordaClara),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(m.conteudo, fontSize = 13.sp, color = TextoPrimarioClaro, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { viewModel.excluirMemoria(m.id) }) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "Esquecer", tint = VermelhoAlerta)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        CartaoClaroEv {
                            Text("🔐 Senha Secreta & Privacidade", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextoPrimarioClaro)
                            Text(
                                "Seus dados já ficam criptografados automaticamente. Se quiser trancar Espaços confidenciais com uma senha que nem o servidor conhece, ative abaixo:",
                                fontSize = 13.sp,
                                color = TextoSecundarioClaro
                            )
                            if (estado.chaveZkDesbloqueada) {
                                Surface(shape = RoundedCornerShape(12.dp), color = VerdeEsmeraldaClaro) {
                                    Text(
                                        "🔓 Senha Secreta ativa neste aparelho",
                                        color = VerdeEsmeralda,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            } else {
                                OutlinedTextField(
                                    value = senhaMestraInput,
                                    onValueChange = { senhaMestraInput = it },
                                    placeholder = {
                                        Text(if (cfg.zkConfigurado) "Digite a Senha Secreta para destrancar" else "Crie uma Senha Secreta da família")
                                    },
                                    visualTransformation = PasswordVisualTransformation(),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        viewModel.configurarOuDesbloquearChaveZk(senhaMestraInput)
                                        senhaMestraInput = ""
                                    },
                                    enabled = senhaMestraInput.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = corDestaque),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (cfg.zkConfigurado) "Destrancar Espaços" else "Ativar Senha Secreta", fontWeight = FontWeight.Bold)
                                }
                            }

                            TextButton(
                                onClick = { mostrarDetalhesTecnicosSeguranca = !mostrarDetalhesTecnicosSeguranca }
                            ) {
                                Text(
                                    if (mostrarDetalhesTecnicosSeguranca) "Ocultar opções avançadas" else "Ver opções avançadas de IA e limpeza total",
                                    color = TextoSecundarioClaro,
                                    fontSize = 12.sp
                                )
                            }

                            if (mostrarDetalhesTecnicosSeguranca) {
                                HorizontalDivider(color = BordaClara)
                                Text("Motor de Inteligência", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextoPrimarioClaro)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = cfg.modoIaSoberana != "local_ollama",
                                        onClick = { viewModel.alternarModoIa("hibrido_blindado") },
                                        label = { Text("✨ Inteligência Rápida Blindada") }
                                    )
                                    FilterChip(
                                        selected = cfg.modoIaSoberana == "local_ollama",
                                        onClick = { viewModel.alternarModoIa("local_ollama") },
                                        label = { Text("🏠 100% Servidor Local") }
                                    )
                                }
                                Text(
                                    text = if (estado.visao.statusAuditoria.integra) "✅ Proteção verificada (${estado.visao.statusAuditoria.totalEventos} registros íntegros)"
                                    else "⚠️ Alerta na verificação de registros",
                                    fontSize = 12.sp,
                                    color = TextoSecundarioClaro
                                )
                                OutlinedButton(
                                    onClick = { viewModel.executarCryptoShredding() },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VermelhoAlerta),
                                    border = BorderStroke(1.dp, VermelhoAlerta.copy(alpha = 0.4f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("🗑️ Apagar todo o histórico e memórias deste perfil")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartaoClaroEv(
    conteudo: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = SuperficieClara,
        border = BorderStroke(1.dp, BordaClara),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = conteudo
        )
    }
}

@Composable
private fun SeletorVozFofinhaEv(
    vozSelecionadaId: String,
    corDestaque: Color,
    corDestaqueSuave: Color,
    aoEscolherEPalarPrevia: (br.com.raevan.familialm.nucleo.assistente.PerfilVozEv) -> Unit
) {
    CartaoClaroEv {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "🌸 Voz da Ev (Toque para ouvir!)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextoPrimarioClaro
                )
                Text(
                    "Escolha uma voz mais fofinha, doce ou animada para a Ev falar com você:",
                    fontSize = 12.sp,
                    color = TextoSecundarioClaro
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SintetizadorVozEv.CATALOGO_VOZES.forEach { perfil ->
                val selecionada = vozSelecionadaId == perfil.id
                Surface(
                    onClick = { aoEscolherEPalarPrevia(perfil) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selecionada) corDestaqueSuave.copy(alpha = 0.55f) else FundoClaro,
                    border = BorderStroke(
                        width = if (selecionada) 1.5.dp else 1.dp,
                        color = if (selecionada) corDestaque else BordaClara
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(perfil.emoji, fontSize = 22.sp)
                            Column {
                                Text(
                                    text = "${perfil.nome} • ${perfil.subtitulo}",
                                    fontWeight = if (selecionada) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = if (selecionada) corDestaque else TextoPrimarioClaro
                                )
                                Text(
                                    text = if (selecionada) "✓ Voz ativa da Ev • Toque para ouvir de novo" else "Toque para ativar e ouvir prévia",
                                    fontSize = 11.sp,
                                    color = TextoSecundarioClaro
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selecionada) corDestaque else SuperficieClara,
                            border = BorderStroke(1.dp, if (selecionada) corDestaque else BordaClara)
                        ) {
                            Text(
                                text = "🔊 Ouvir",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selecionada) Color.White else TextoPrimarioClaro,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PainelConfiguracaoAssistenteEv(corDestaque: Color) {
    val contexto = LocalContext.current
    LaunchedEffect(Unit) {
        PreferenciasAssistenteEv.inicializar(contexto)
    }
    val prefs by PreferenciasAssistenteEv.estado.collectAsState()
    val sintetizadorPrevia = remember(contexto) { SintetizadorVozEv(contexto) }
    DisposableEffect(sintetizadorPrevia) {
        onDispose { sintetizadorPrevia.encerrar() }
    }

    val launcherPermissaoMicWake = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedida ->
        if (concedida) {
            PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
            ServicoWakeWordEv.iniciar(contexto)
            SintetizadorVozEv.tocarSinalAcionamentoOkEv()
            Toast.makeText(contexto, "✨ Escuta 'Ok Ev' ativada!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(contexto, "Conceda permissão de microfone para ativar o modo 'Ok Ev'.", Toast.LENGTH_LONG).show()
        }
    }

    val corDestaqueSuave = if (corDestaque == IndigoEvPessoal) IndigoEvClaro else VerdeEsmeraldaClaro

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SeletorVozFofinhaEv(
                vozSelecionadaId = prefs.vozEvId,
                corDestaque = corDestaque,
                corDestaqueSuave = corDestaqueSuave,
                aoEscolherEPalarPrevia = { perfil ->
                    PreferenciasAssistenteEv.definirVozEv(contexto, perfil.id)
                    sintetizadorPrevia.falar(texto = perfil.frasePrevia, vozId = perfil.id)
                }
            )
        }

        item {
            CartaoClaroEv {
                Text(
                    "🎙️ Chamar por Voz (\"Ok Ev\" / \"Oi Ev\")",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextoPrimarioClaro
                )
                Text(
                    "Diga \"Ok Ev\" ou \"Oi Ev, apaga a luz da sala\"! Ao ouvir você, a Ev toca um sinal fofinho (Plim-Plim ✨), vibra e abre na hora.",
                    fontSize = 12.sp,
                    color = TextoSecundarioClaro
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Escuta \"Ok Ev\" ativa", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextoPrimarioClaro)
                        Text(
                            if (prefs.servicoEscutaRodando) "🟢 Ouvindo agora • Diga \"Ok Ev\""
                            else "⚪ Toque na chave ao lado para ligar",
                            fontSize = 12.sp,
                            color = if (prefs.servicoEscutaRodando) corDestaque else TextoSecundarioClaro
                        )
                    }
                    Switch(
                        checked = prefs.servicoEscutaRodando,
                        onCheckedChange = { ativar ->
                            if (ativar) {
                                val okMic = ContextCompat.checkSelfPermission(
                                    contexto,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (okMic) {
                                    PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
                                    ServicoWakeWordEv.iniciar(contexto)
                                    SintetizadorVozEv.tocarSinalAcionamentoOkEv()
                                } else {
                                    launcherPermissaoMicWake.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            } else {
                                PreferenciasAssistenteEv.definirWakeWordManual(contexto, false)
                                ServicoWakeWordEv.parar(contexto)
                            }
                        }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            SintetizadorVozEv.tocarSinalAcionamentoOkEv()
                            contexto.startActivity(
                                Intent(contexto, EvAssistActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("🔔 Testar \"Ok Ev\" Agora", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    if (!Settings.canDrawOverlays(contexto)) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    contexto.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${contexto.packageName}")
                                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🪟 Abrir sobre Apps", fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = BordaClara)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("⚡ Auto-ligar no Carregador", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextoPrimarioClaro)
                        Text("Mantém o 'Ok Ev' ligado enquanto carrega", fontSize = 11.sp, color = TextoSecundarioClaro)
                    }
                    Switch(
                        checked = prefs.autoAtivarNoCarregador,
                        onCheckedChange = { PreferenciasAssistenteEv.definirAutoCarregador(contexto, it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🎧 Auto-ligar no Bluetooth (Carro / Fone)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextoPrimarioClaro)
                        Text("Chame a Ev dirigindo ou pelo fone sem usar as mãos", fontSize = 11.sp, color = TextoSecundarioClaro)
                    }
                    Switch(
                        checked = prefs.autoAtivarNoBluetooth,
                        onCheckedChange = { PreferenciasAssistenteEv.definirAutoBluetooth(contexto, it) }
                    )
                }
            }
        }

        item {
            CartaoClaroEv {
                Text(
                    "✨ Ev no Botão Power do Celular",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextoPrimarioClaro
                )
                Text(
                    "Você também pode definir a Ev como Assistente Padrão do Android para chamá-la segurando o Botão Power em qualquer tela (gasta zero bateria):",
                    fontSize = 12.sp,
                    color = TextoSecundarioClaro
                )
                Button(
                    onClick = {
                        val aberto = runCatching {
                            contexto.startActivity(
                                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                            true
                        }.getOrElse {
                            runCatching {
                                contexto.startActivity(
                                    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                                true
                            }.getOrDefault(false)
                        }
                        if (!aberto) {
                            Toast.makeText(
                                contexto,
                                "Abra Configurações -> Apps padrão -> App de assistente digital e escolha Ev.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = corDestaque),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("⚙️ Definir Ev como Assistente Padrão", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        EvQuickSettingsTileService.solicitarFixarNaBarraRapida(contexto) { msg ->
                            Toast.makeText(contexto, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("📌 Fixar Atalho da Ev na Barra Rápida do Topo", fontSize = 12.sp)
                }
            }
        }

        item {
            CartaoClaroEv {
                Text("🔊 Resposta Falada & Transcrição", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextoPrimarioClaro)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Responder em Voz Alta", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextoPrimarioClaro)
                        Text("A Ev fala com a voz fofinha escolhida acima", fontSize = 11.sp, color = TextoSecundarioClaro)
                    }
                    Switch(
                        checked = prefs.responderPorVoz,
                        onCheckedChange = { PreferenciasAssistenteEv.definirResponderPorVoz(contexto, it) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Transcrição Privada de Alta Precisão", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextoPrimarioClaro)
                        Text("Reconhece sua voz no servidor privado da família", fontSize = 11.sp, color = TextoSecundarioClaro)
                    }
                    Switch(
                        checked = prefs.preferirWhisperPrivado,
                        onCheckedChange = { PreferenciasAssistenteEv.definirPreferirWhisperPrivado(contexto, it) }
                    )
                }
            }
        }
    }
}
