package br.com.raevan.familialm.apresentacao.muse

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity
import br.com.raevan.familialm.nucleo.assistente.EvQuickSettingsTileService
import br.com.raevan.familialm.nucleo.assistente.PreferenciasAssistenteEv
import br.com.raevan.familialm.nucleo.assistente.ServicoWakeWordEv
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.*
import br.com.raevan.familialm.nucleo.seguranca.GerenciadorChaveZeroKnowledge
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaMuseSoberano(
    viewModel: MuseViewModel,
    aoVoltar: (() -> Unit)? = null
) {
    val estado by viewModel.estado.collectAsState()
    val contexto = LocalContext.current
    var textoInput by remember { mutableStateOf("") }
    var responderPorVoz by remember { mutableStateOf(true) }
    var falandoAgora by remember { mutableStateOf(false) }
    var objetivoMissao by remember { mutableStateOf("") }
    var promptEspaco by remember { mutableStateOf("") }
    var usarE2eeEspaco by remember { mutableStateOf(false) }
    var senhaMestraInput by remember { mutableStateOf("") }

    var ttsRef by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(contexto) {
        var instancia: TextToSpeech? = null
        instancia = TextToSpeech(contexto) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instancia?.language = Locale("pt", "BR")
                instancia?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        falandoAgora = true
                        viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.FALANDO)
                    }

                    override fun onDone(utteranceId: String?) {
                        falandoAgora = false
                        viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        falandoAgora = false
                        viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                    }
                })
            }
        }
        ttsRef = instancia
        onDispose {
            instancia.stop()
            instancia.shutdown()
        }
    }

    LaunchedEffect(estado.ultimaRespostaParaFalar) {
        val fala = estado.ultimaRespostaParaFalar
        if (!fala.isNullOrBlank() && responderPorVoz) {
            ttsRef?.speak(fala, TextToSpeech.QUEUE_FLUSH, null, "muse_utt_${System.currentTimeMillis()}")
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
    val avatarAtivo = if (estado.escopo == EscopoMuse.PESSOAL) cfg.avatarMusePessoal else cfg.avatarFamilia
    val nomeAtivo = if (estado.escopo == EscopoMuse.PESSOAL) cfg.nomeMusePessoal else cfg.nomeAgenteFamilia
    val corDestaque = if (estado.escopo == EscopoMuse.PESSOAL) Color(0xFF6366F1) else Color(0xFF10B981)

    val familiaIdAtiva = remember {
        try { GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva() } catch (_: Throwable) { "" }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(nomeAtivo, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            text = if (estado.escopo == EscopoMuse.PESSOAL) "🔒 Enclave Pessoal Criptografado" else "🏠 Enclave Família Multi-Tenant",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    if (aoVoltar != null) {
                        IconButton(onClick = aoVoltar) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp)
        ) {
            estado.mensagemFeedback?.let { msg ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = corDestaque.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.limparFeedback() }) { Text("OK") }
                    }
                }
            }

            // CHAVE SELETORA: MEU MUSE PESSOAL 🔒 | MUSE DA CASA 🏠
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EscopoMuse.entries.forEach { esc ->
                    val sel = estado.escopo == esc
                    Button(
                        onClick = { viewModel.alternarEscopo(esc) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (sel) {
                                if (esc == EscopoMuse.PESSOAL) Color(0xFF6366F1) else Color(0xFF10B981)
                            } else Color.Transparent,
                            contentColor = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Text(esc.rotuloCurto, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Abas do Muse Soberano
            val abas = listOf(
                "💬 Voz & Chat",
                "🎙️ Ok Ev",
                "✅ Aprovar (${estado.visao.aprovacoes.size})",
                "🚀 Missões",
                "✨ Espaços",
                "🎨 Avatar",
                "🛡️ Cripto"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                abas.forEachIndexed { idx, rotulo ->
                    FilterChip(
                        selected = estado.abaSelecionada == idx,
                        onClick = { viewModel.selecionarAba(idx) },
                        label = { Text(rotulo, fontSize = 12.sp) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            when (estado.abaSelecionada) {
                0 -> {
                    // ABA 0: AVATAR VIVO + VOZ + CONVERSA
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = corDestaque.copy(alpha = 0.10f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AvatarMuseAnimado(
                                config = avatarAtivo,
                                estado = estado.estadoAvatar,
                                tamanho = 76.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(nomeAtivo, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = when (estado.estadoAvatar) {
                                        EstadoAnimacaoAvatar.OUVINDO -> "🎙️ Ouvindo sua voz..."
                                        EstadoAnimacaoAvatar.PENSANDO -> "🧠 Raciocinando no Enclave..."
                                        EstadoAnimacaoAvatar.FALANDO -> "🔊 Falando em Português..."
                                        EstadoAnimacaoAvatar.COMEMORANDO -> "🎉 Ação concluída!"
                                        EstadoAnimacaoAvatar.IDLE -> "🛡️ AES-256-GCM • Toque no microfone"
                                    },
                                    fontSize = 12.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            ttsRef?.stop()
                                            falandoAgora = false
                                            viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.OUVINDO)
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale com $nomeAtivo...")
                                            }
                                            try {
                                                launcherVoz.launch(intent)
                                            } catch (_: Exception) {
                                                viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Voz", fontSize = 12.sp)
                                    }
                                    if (falandoAgora) {
                                        OutlinedButton(
                                            onClick = {
                                                ttsRef?.stop()
                                                falandoAgora = false
                                                viewModel.definirEstadoAvatar(EstadoAnimacaoAvatar.IDLE)
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("⏹️ Parar", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(estado.visao.conversas) { msg ->
                            val ehUser = msg.papel == "user"
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = if (ehUser) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (ehUser) corDestaque else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.widthIn(max = 290.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = msg.conteudo,
                                            color = if (ehUser) Color.White else MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp
                                        )
                                        if (!ehUser) {
                                            Text(
                                                text = "🛡️ AES-256-GCM ${msg.provedorIa?.let { "• $it" }.orEmpty()}",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = textoInput,
                            onValueChange = { textoInput = it },
                            placeholder = {
                                Text(
                                    if (estado.escopo == EscopoMuse.PESSOAL) "Mensagem privada..."
                                    else "Peça conta, rotina, espaço..."
                                )
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        IconButton(
                            onClick = {
                                val enviar = textoInput
                                textoInput = ""
                                viewModel.enviarMensagem(enviar, superficie = "android", falarAoResponder = responderPorVoz)
                            },
                            enabled = textoInput.isNotBlank() && !estado.enviando
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar", tint = corDestaque)
                        }
                    }
                }

                1 -> {
                    PainelConfiguracaoAssistenteEv(corDestaque = corDestaque)
                }

                2 -> {
                    // ABA 2: APROVAÇÕES
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (estado.visao.aprovacoes.isEmpty()) {
                            item {
                                Text("Nenhuma ação sensível aguardando aprovação.", modifier = Modifier.padding(16.dp))
                            }
                        }
                        items(estado.visao.aprovacoes) { ap ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(ap.tituloAcao, fontWeight = FontWeight.Bold)
                                    Text(ap.descricaoImpacto, fontSize = 13.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { viewModel.decidirAprovacao(ap.id, true) }) {
                                            Text("✅ Aprovar")
                                        }
                                        OutlinedButton(onClick = { viewModel.decidirAprovacao(ap.id, false) }) {
                                            Text("❌ Recusar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    // ABA 3: MISSÕES EM 2º PLANO
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("🚀 Nova Missão em 2º Plano", fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = objetivoMissao,
                                        onValueChange = { objetivoMissao = it },
                                        label = { Text("Descreva o objetivo para o Muse") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.criarMissao(objetivoMissao)
                                            objetivoMissao = ""
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Iniciar Missão") }
                                }
                            }
                        }
                        items(estado.visao.missoes) { m ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${m.titulo} (${m.status})", fontWeight = FontWeight.Bold)
                                    m.resultadoFinal?.let { Text(it, fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                }

                4 -> {
                    // ABA 4: ESPAÇOS CRIPTOGRAFADOS
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("✨ Criar Espaço Sob Medida", fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = promptEspaco,
                                        onValueChange = { promptEspaco = it },
                                        label = { Text("Ex: Viagem em família orçamento R$ 3.500") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = usarE2eeEspaco, onCheckedChange = { usarE2eeEspaco = it })
                                        Text("🔒 Blindar com Chave Zero-Knowledge E2EE", fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.criarEspaco(promptEspaco, usarE2eeEspaco)
                                            promptEspaco = ""
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Gerar Espaço") }
                                }
                            }
                        }
                        items(estado.visao.espacos) { sp ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${sp.icone} ${sp.titulo}", fontWeight = FontWeight.Bold)
                                    if (sp.criptografadoE2ee && !sp.conteudoE2ee.isNullOrBlank()) {
                                        val dec = GerenciadorChaveZeroKnowledge.descriptografarSeNecessario(
                                            sp.conteudoE2ee,
                                            familiaIdAtiva
                                        )
                                        Text(
                                            text = if (dec.startsWith("enc:v1:")) "🔒 Conteúdo E2EE bloqueado. Desbloqueie na aba Cripto." else "🔓 $dec",
                                            fontSize = 12.sp
                                        )
                                    } else {
                                        sp.checklist.forEach { item ->
                                            Text("• ${if (item.concluido) "✅" else "⬜"} ${item.texto}", fontSize = 13.sp)
                                        }
                                        if (sp.notasTexto.isNotBlank()) {
                                            Text(sp.notasTexto, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                5 -> {
                    // ABA 5: PERSONALIZADOR DE AVATAR BONITINHO
                    LazyColumn {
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
                    }
                }

                6 -> {
                    // ABA 6: CRIPTOGRAFIA ZERO-KNOWLEDGE, MEMÓRIAS & AUDITORIA SHA-256
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("🔐 Camada 1 — Chave Zero-Knowledge (AES-256-GCM)", fontWeight = FontWeight.Bold)
                                    if (estado.chaveZkDesbloqueada) {
                                        Text("🔓 Chave ativa em memória neste dispositivo.", color = Color(0xFF10B981))
                                    } else {
                                        OutlinedTextField(
                                            value = senhaMestraInput,
                                            onValueChange = { senhaMestraInput = it },
                                            label = {
                                                Text(
                                                    if (cfg.zkConfigurado) "Frase Mestra para Desbloquear"
                                                    else "Criar Frase Mestra da Família"
                                                )
                                            },
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                viewModel.configurarOuDesbloquearChaveZk(senhaMestraInput)
                                                senhaMestraInput = ""
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (cfg.zkConfigurado) "🔓 Desbloquear E2EE" else "🛡️ Ativar E2EE")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("🧠 Motor de IA Soberana", fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = cfg.modoIaSoberana == "local_ollama",
                                            onClick = { viewModel.alternarModoIa("local_ollama") },
                                            label = { Text("🏠 Local RTX 5060") }
                                        )
                                        FilterChip(
                                            selected = cfg.modoIaSoberana != "local_ollama",
                                            onClick = { viewModel.alternarModoIa("hibrido_blindado") },
                                            label = { Text("🛡️ Híbrido PII Shield") }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("🔥 Memórias & Crypto-Shredding (${estado.escopo.rotuloCurto})", fontWeight = FontWeight.Bold)
                                    Button(
                                        onClick = { viewModel.executarCryptoShredding() },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("🔥 Autodestruição Criptográfica deste Escopo")
                                    }
                                    estado.visao.memorias.forEach { m ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(m.conteudo, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { viewModel.excluirMemoria(m.id) }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Esquecer")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("⛓️ Auditoria Hash-Chain SHA-256", fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (estado.visao.statusAuditoria.integra) "✅ Íntegra (${estado.visao.statusAuditoria.totalEventos} blocos)"
                                        else "❌ Divergência detectada!",
                                        fontSize = 13.sp
                                    )
                                    if (estado.visao.statusAuditoria.ultimoHash.isNotBlank()) {
                                        Text(
                                            text = "Último Hash: ${estado.visao.statusAuditoria.ultimoHash.take(28)}...",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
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
private fun PainelConfiguracaoAssistenteEv(corDestaque: Color) {
    val contexto = LocalContext.current
    LaunchedEffect(Unit) {
        PreferenciasAssistenteEv.inicializar(contexto)
    }
    val prefs by PreferenciasAssistenteEv.estado.collectAsState()

    val launcherPermissaoMicWake = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedida ->
        if (concedida) {
            PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
            ServicoWakeWordEv.iniciar(contexto)
            Toast.makeText(contexto, "✨ Escuta 'Oi Ev' ativada!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(contexto, "Conceda permissão de microfone para ativar o modo 'Oi Ev'.", Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = corDestaque.copy(alpha = 0.12f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "✨ Ev como Assistente Padrão do Celular",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        "Substitua o Google Assistente / Gemini / Bixby pela Ev Soberana! Segure o Botão Power, deslize do canto inferior ou aperte o fone Bluetooth em qualquer tela para chamar o Overlay Flutuante Criptografado da Ev (zero consumo extra de bateria).",
                        fontSize = 13.sp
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
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("⚙️ Definir Ev como Assistente Padrão do Android")
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                contexto.startActivity(
                                    Intent(contexto, EvAssistActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🎙️ Testar Overlay Agora", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                EvQuickSettingsTileService.solicitarFixarNaBarraRapida(contexto) { msg ->
                                    Toast.makeText(contexto, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("📌 Barra Rápida", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "🎙️ Modo Mãos-Livres (\"Oi Ev\" / \"Ei Ev\")",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        "Diga \"Oi Ev, desliga a luz da sala\" sem tocar no celular! A detecção da palavra de ativação roda localmente no aparelho — nenhum áudio contínuo vai para a nuvem.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ativar escuta \"Oi Ev\" agora", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (prefs.servicoEscutaRodando) "🟢 Ouvindo localmente em 1º plano"
                                else "⚪ Pausado (economia total de bateria)",
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = prefs.wakeWordManualAtivo || prefs.servicoEscutaRodando,
                            onCheckedChange = { ativar ->
                                if (ativar) {
                                    val okMic = ContextCompat.checkSelfPermission(
                                        contexto,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (okMic) {
                                        PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
                                        ServicoWakeWordEv.iniciar(contexto)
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

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("⚡ Auto-ligar no Carregador / Mesa", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Liga o 'Oi Ev' ao conectar na tomada e pausa ao tirar", fontSize = 11.sp)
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
                            Text("🎧 Auto-ligar no Bluetooth (Carro / Fone)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Ideal para dirigir e controlar portão, luzes e agenda por voz", fontSize = 11.sp)
                        }
                        Switch(
                            checked = prefs.autoAtivarNoBluetooth,
                            onCheckedChange = { PreferenciasAssistenteEv.definirAutoBluetooth(contexto, it) }
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("🛡️ Motor de Voz Privado (Faster-Whisper GPU)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Usar Faster-Whisper GPU Soberano", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Transcreve na RTX 5060 privada da família com parada automática por silêncio", fontSize = 11.sp)
                        }
                        Switch(
                            checked = prefs.preferirWhisperPrivado,
                            onCheckedChange = { PreferenciasAssistenteEv.definirPreferirWhisperPrivado(contexto, it) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("🔊 Responder em Voz Alta (TTS PT-BR)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("A Ev confirma verbalmente quando apaga uma luz ou responde", fontSize = 11.sp)
                        }
                        Switch(
                            checked = prefs.responderPorVoz,
                            onCheckedChange = { PreferenciasAssistenteEv.definirResponderPorVoz(contexto, it) }
                        )
                    }
                }
            }
        }
    }
}
