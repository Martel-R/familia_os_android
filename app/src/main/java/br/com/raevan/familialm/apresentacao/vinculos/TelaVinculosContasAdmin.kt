package br.com.raevan.familialm.apresentacao.vinculos

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.nucleo.assistente.PreferenciasAssistenteEv
import br.com.raevan.familialm.nucleo.assistente.ServicoWakeWordEv
import br.com.raevan.familialm.nucleo.tema.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val PORTAL_FAMILIA_URL = "https://familia.martel.page"
private const val AI_FAMILIA_URL = "https://ai-familia.martel.page"

private data class ContaGoogleDiagnosticada(
    val email: String,
    val valida: Boolean,
    val temGmail: Boolean,
    val temAgenda: Boolean,
    val precisaReconectar: Boolean,
    val motivo: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaVinculosContasAdmin(
    modoPrimeiroAcesso: Boolean,
    aoConcluirOuVoltar: () -> Unit,
    aoAbrirAutomacao: () -> Unit = {},
    aoAbrirCofre: () -> Unit = {}
) {
    val contexto = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val prefsEv by PreferenciasAssistenteEv.estado.collectAsState()

    val sessao = remember { runCatching { GerenciadorSessao.obterInstancia() }.getOrNull() }
    val familiaId = remember { sessao?.obterFamiliaIdAtiva() ?: GerenciadorSessao.DEFAULT_FAMILIA_ID }
    val nomeFamilia = remember { sessao?.obterNomeFamiliaAtiva() ?: "Sua Família" }
    val nomeAdmin = remember { sessao?.obterUsuarioNomeAtivo() ?: "Admin" }

    var googleConectado by remember { mutableStateOf(false) }
    var googleConfiguradoServidor by remember { mutableStateOf(true) }
    var googleEmail by remember { mutableStateOf("") }
    var contasGoogle by remember { mutableStateOf<List<ContaGoogleDiagnosticada>>(emptyList()) }
    var abrindoGoogleOAuth by remember { mutableStateOf(false) }

    var whatsappConectado by remember { mutableStateOf(false) }
    var whatsappDetalhe by remember { mutableStateOf("Verificando instância da família...") }

    var qtdDispositivosCasa by remember { mutableIntStateOf(0) }
    var urlCalendarioIcs by remember { mutableStateOf(sessao?.obterUrlCalendarioIcs().orEmpty()) }
    var icsSalvo by remember { mutableStateOf(sessao?.obterUrlCalendarioIcs()?.isNotBlank() == true) }

    var temPermissaoMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var temPermissaoOverlay by remember {
        mutableStateOf(Settings.canDrawOverlays(contexto))
    }

    fun recarregarStatusVinculos() {
        temPermissaoMic = ContextCompat.checkSelfPermission(
            contexto,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        temPermissaoOverlay = Settings.canDrawOverlays(contexto)

        scope.launch {
            val statusGoogle = withContext(Dispatchers.IO) {
                consultarJsonGet("$PORTAL_FAMILIA_URL/api/google-calendar/status?familiaId=$familiaId")
                    ?: consultarJsonGet("$AI_FAMILIA_URL/api/muse/email/status?familiaId=$familiaId")
            }
            if (statusGoogle != null) {
                googleConfiguradoServidor = statusGoogle.optBoolean("configured", true)
                googleConectado = statusGoogle.optBoolean("connected", false)
                googleEmail = statusGoogle.optString("email", "")
                val arr = statusGoogle.optJSONArray("accounts")
                val lista = mutableListOf<ContaGoogleDiagnosticada>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val em = obj.optString("email")
                        if (em.isNotBlank()) {
                            lista.add(
                                ContaGoogleDiagnosticada(
                                    email = em,
                                    valida = obj.optBoolean("valid", false),
                                    temGmail = obj.optBoolean("hasGmail", false),
                                    temAgenda = obj.optBoolean("hasCalendar", false),
                                    precisaReconectar = obj.optBoolean("needsReconnect", false),
                                    motivo = obj.optString("reason", "")
                                )
                            )
                        }
                    }
                } else if (googleEmail.isNotBlank()) {
                    lista.add(
                        ContaGoogleDiagnosticada(
                            email = googleEmail,
                            valida = googleConectado,
                            temGmail = statusGoogle.optBoolean("hasGmail", true),
                            temAgenda = statusGoogle.optBoolean("hasCalendar", true),
                            precisaReconectar = false,
                            motivo = "Conta vinculada"
                        )
                    )
                }
                contasGoogle = lista
            }

            val statusWpp = withContext(Dispatchers.IO) {
                consultarJsonGet("$PORTAL_FAMILIA_URL/api/whatsapp/config?familiaId=$familiaId")
            }
            if (statusWpp != null) {
                val cfg = statusWpp.optJSONObject("config") ?: statusWpp
                val instancia = cfg.optString("instance_name").ifBlank { cfg.optString("instanceName") }
                val ativo = cfg.optBoolean("ativo", false) || statusWpp.optBoolean("connected", false) || instancia.isNotBlank()
                whatsappConectado = ativo
                whatsappDetalhe = if (ativo) {
                    if (instancia.isNotBlank()) "Instância ativa: $instancia" else "Notificações e Ev no WhatsApp ativos"
                } else {
                    "Conecte o WhatsApp para lembretes e alertas da Ev"
                }
            } else {
                whatsappDetalhe = "Pronto para vincular no Portal da Família"
            }

            val dispositivos = runCatching { ClienteMuseApi.listarDispositivosCasa(familiaId) }.getOrDefault(emptyList())
            qtdDispositivosCasa = dispositivos.size
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                recarregarStatusVinculos()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launcherMic = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedida ->
        temPermissaoMic = concedida
        if (concedida) {
            PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
            ServicoWakeWordEv.iniciar(contexto)
        }
    }

    fun iniciarConexaoGoogle(loginHintEmail: String? = null) {
        abrindoGoogleOAuth = true
        scope.launch {
            val queryHint = if (!loginHintEmail.isNullOrBlank()) {
                "?returnTo=/vinculos&loginHint=${Uri.encode(loginHintEmail)}"
            } else {
                "?returnTo=/vinculos"
            }
            val resp = withContext(Dispatchers.IO) {
                consultarJsonGet("$PORTAL_FAMILIA_URL/api/google-calendar/auth-url$queryHint")
            }
            abrindoGoogleOAuth = false
            val authUrl = resp?.optString("url").orEmpty()
            if (authUrl.startsWith("http")) {
                runCatching {
                    contexto.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            } else {
                runCatching {
                    contexto.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("$PORTAL_FAMILIA_URL/vinculos")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
                Toast.makeText(
                    contexto,
                    "Abrindo Portal da Família para concluir vínculo Google...",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun concluirFluxo() {
        sessao?.marcarOnboardingVinculosConcluido()
        aoConcluirOuVoltar()
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (modoPrimeiroAcesso) "Vincular Contas da Família" else "Vínculos & Integrações",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp,
                                color = TextoPrimarioClaro
                            )
                            Text(
                                text = "$nomeFamilia • Admin: $nomeAdmin",
                                fontSize = 12.sp,
                                color = TextoSecundarioClaro
                            )
                        }
                    },
                    navigationIcon = {
                        if (!modoPrimeiroAcesso) {
                            IconButton(onClick = aoConcluirOuVoltar) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Voltar",
                                    tint = TextoPrimarioClaro
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { recarregarStatusVinculos() }) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Atualizar status",
                                tint = VerdeEsmeralda
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = SuperficieClara)
                )
                HorizontalDivider(thickness = 1.dp, color = BordaClara)
            }
        },
        bottomBar = {
            Surface(
                color = SuperficieClara,
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Button(
                        onClick = { concluirFluxo() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda)
                    ) {
                        Text(
                            text = if (modoPrimeiroAcesso) "Continuar para o Familia OS →" else "Salvar e Voltar",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }
                    if (modoPrimeiroAcesso) {
                        TextButton(onClick = { concluirFluxo() }) {
                            Text(
                                "Configurar outros vínculos depois (em Mais → Vínculos)",
                                fontSize = 12.sp,
                                color = TextoSecundarioClaro
                            )
                        }
                    }
                }
            }
        },
        containerColor = FundoClaro
    ) { preenchimento ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(preenchimento)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VerdeEsmeraldaClaro.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, VerdeEsmeralda.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(VerdeEsmeralda),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (modoPrimeiroAcesso) {
                                    "✨ Boas-vindas, $nomeAdmin!"
                                } else {
                                    "🛡️ Central Soberana de Vínculos"
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = TextoPrimarioClaro
                            )
                            Text(
                                text = "Conecte o Google e os serviços da família para a Ev sincronizar agendas, lembretes, casa inteligente e conversar ao vivo com criptografia ponta-a-ponta.",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = TextoSecundarioClaro
                            )
                        }
                    }
                }
            }

            item {
                val todasPerfeitas = contasGoogle.isNotEmpty() && contasGoogle.all { it.valida && it.temGmail && it.temAgenda }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SuperficieClara,
                    border = BorderStroke(
                        1.dp,
                        if (todasPerfeitas) VerdeEsmeralda.copy(alpha = 0.45f)
                        else if (contasGoogle.isNotEmpty()) Color(0xFFF59E0B).copy(alpha = 0.55f)
                        else BordaClara
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF2563EB).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.EventAvailable, contentDescription = null, tint = Color(0xFF2563EB))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Contas Google (E-mail Gmail & Agenda)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TextoPrimarioClaro
                                )
                                Text(
                                    when {
                                        todasPerfeitas -> "${contasGoogle.size} conta(s) com Gmail + Agenda ativos ✅"
                                        contasGoogle.isNotEmpty() -> "⚠️ Atenção em permissões de E-mail/Agenda abaixo"
                                        else -> "Não vinculado"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (todasPerfeitas) VerdeEsmeralda else if (contasGoogle.isNotEmpty()) Color(0xFFD97706) else TextoSecundarioClaro
                                )
                            }
                        }

                        if (contasGoogle.isEmpty()) {
                            Text(
                                "Conecte seu Gmail e Google Agenda para a Ev ler, resumir e enviar e-mails por voz na Live Conversation.",
                                fontSize = 12.sp,
                                color = TextoSecundarioClaro
                            )
                        } else {
                            contasGoogle.forEach { conta ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = FundoClaro,
                                    border = BorderStroke(
                                        1.dp,
                                        if (!conta.precisaReconectar) VerdeEsmeralda.copy(alpha = 0.35f)
                                        else Color(0xFFF59E0B).copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = conta.email,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = TextoPrimarioClaro
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = if (conta.temGmail) "📧 Gmail ✅" else "📧 Gmail ⚠️",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (conta.temGmail) VerdeEsmeralda else Color(0xFFD97706)
                                            )
                                            Text(
                                                text = if (conta.temAgenda) "📅 Agenda ✅" else "📅 Agenda ⚠️",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (conta.temAgenda) VerdeEsmeralda else Color(0xFFD97706)
                                            )
                                        }
                                        if (conta.motivo.isNotBlank()) {
                                            Text(
                                                text = conta.motivo,
                                                fontSize = 11.sp,
                                                color = TextoSecundarioClaro
                                            )
                                        }
                                        if (conta.precisaReconectar) {
                                            Button(
                                                onClick = { iniciarConexaoGoogle(conta.email) },
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "Reconectar ${conta.email} (Gmail + Agenda)",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { iniciarConexaoGoogle(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                when {
                                    abrindoGoogleOAuth -> "Abrindo Google..."
                                    contasGoogle.isEmpty() -> "Conectar Conta Google (Gmail & Agenda)"
                                    else -> "+ Vincular outra conta de E-mail Google"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            item {
                val okEvCompleto = temPermissaoMic && prefsEv.servicoEscutaRodando && temPermissaoOverlay
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SuperficieClara,
                    border = BorderStroke(
                        1.dp,
                        if (okEvCompleto) VerdeEsmeralda.copy(alpha = 0.45f) else BordaClara
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VerdeEsmeralda.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = VerdeEsmeralda)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Ev Externa & Live Conversation",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TextoPrimarioClaro
                                )
                                Text(
                                    if (okEvCompleto) "🟢 \"Ok Ev\" + Tela Live Externa ativos (sem pausar sua música!)"
                                    else "Ative para chamar \"Ok Ev\" fora do app e conversar direto em tela Live",
                                    fontSize = 12.sp,
                                    color = if (okEvCompleto) VerdeEsmeralda else TextoSecundarioClaro
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (!temPermissaoMic) {
                                        launcherMic.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        PreferenciasAssistenteEv.definirWakeWordManual(contexto, true)
                                        ServicoWakeWordEv.iniciar(contexto)
                                        recarregarStatusVinculos()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (temPermissaoMic && prefsEv.servicoEscutaRodando) "🎙️ Ok Ev Ativo ✓"
                                    else "1. Ativar Microfone",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Button(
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
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (temPermissaoOverlay) VerdeEsmeralda else AzulPrimario
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (temPermissaoOverlay) "🪟 Tela Externa ✓"
                                    else "2. Liberar Tela Live",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    contexto.startActivity(
                                        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                "⚡ Definir Ev como Assistente Padrão do Celular (Botão Power)",
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            item {
                CartaoVinculoServico(
                    icone = Icons.Default.Chat,
                    corIcone = Color(0xFF16A34A),
                    titulo = "WhatsApp da Família & Alertas da Ev",
                    conectado = whatsappConectado,
                    rotuloStatus = if (whatsappConectado) "Ativo ✅" else "Opcional",
                    descricao = whatsappDetalhe,
                    rotuloBotaoPrincipal = if (whatsappConectado) "Gerenciar WhatsApp" else "Vincular WhatsApp",
                    aoClicarPrincipal = {
                        runCatching {
                            contexto.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("$PORTAL_FAMILIA_URL/usuarios")).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    }
                )
            }

            item {
                val haAtivo = qtdDispositivosCasa > 0
                CartaoVinculoServico(
                    icone = Icons.Default.Home,
                    corIcone = Color(0xFFF59E0B),
                    titulo = "Casa Inteligente (Home Assistant)",
                    conectado = haAtivo,
                    rotuloStatus = if (haAtivo) "$qtdDispositivosCasa dispositivos ✅" else "Conectar Casa",
                    descricao = if (haAtivo) {
                        "$qtdDispositivosCasa luzes, sensores e aparelhos prontos para comandos de voz com a Ev."
                    } else {
                        "Controle luzes, ar-condicionado, portão e câmeras dizendo \"Ok Ev\"."
                    },
                    rotuloBotaoPrincipal = "Abrir Casa Conectada",
                    aoClicarPrincipal = aoAbrirAutomacao
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SuperficieClara,
                    border = BorderStroke(1.dp, if (icsSalvo) VerdeEsmeralda.copy(alpha = 0.45f) else BordaClara),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF0284C7).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = Color(0xFF0284C7))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Outlook, iCloud ou Agenda Externa (ICS)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TextoPrimarioClaro
                                )
                                Text(
                                    if (icsSalvo) "Calendário externo vinculado ✅"
                                    else "Cole um link .ics do Microsoft Outlook ou Apple Calendar",
                                    fontSize = 12.sp,
                                    color = if (icsSalvo) VerdeEsmeralda else TextoSecundarioClaro
                                )
                            }
                        }

                        OutlinedTextField(
                            value = urlCalendarioIcs,
                            onValueChange = { urlCalendarioIcs = it },
                            placeholder = { Text("https://outlook.office365.com/owa/calendar/.../reachcalendar.ics", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                sessao?.salvarUrlCalendarioIcs(urlCalendarioIcs)
                                icsSalvo = urlCalendarioIcs.isNotBlank()
                                Toast.makeText(
                                    contexto,
                                    if (icsSalvo) "Calendário ICS vinculado com sucesso!" else "Link ICS removido.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Salvar Calendário", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }

            item {
                CartaoVinculoServico(
                    icone = Icons.Default.Lock,
                    corIcone = Color(0xFF7C3AED),
                    titulo = "Cofre Criptografado Zero-Knowledge",
                    conectado = true,
                    rotuloStatus = "AES-256-GCM Ativo 🔒",
                    descricao = "Senhas, documentos e segredos da família criptografados localmente antes de sair do aparelho.",
                    rotuloBotaoPrincipal = "Abrir Cofre da Família",
                    aoClicarPrincipal = aoAbrirCofre
                )
            }
        }
    }
}

@Composable
private fun CartaoVinculoServico(
    icone: ImageVector,
    corIcone: Color,
    titulo: String,
    conectado: Boolean,
    rotuloStatus: String,
    descricao: String,
    rotuloBotaoPrincipal: String,
    aoClicarPrincipal: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SuperficieClara,
        border = BorderStroke(
            1.dp,
            if (conectado) VerdeEsmeralda.copy(alpha = 0.45f) else BordaClara
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(corIcone.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icone, contentDescription = null, tint = corIcone)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titulo,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = TextoPrimarioClaro
                    )
                    Text(
                        text = rotuloStatus,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (conectado) VerdeEsmeralda else TextoSecundarioClaro
                    )
                }
            }

            Text(
                text = descricao,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextoSecundarioClaro
            )

            Button(
                onClick = aoClicarPrincipal,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (conectado) corIcone.copy(alpha = 0.14f) else corIcone,
                    contentColor = if (conectado) corIcone else Color.White
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = rotuloBotaoPrincipal,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private fun consultarJsonGet(urlStr: String): JSONObject? {
    var conn: HttpURLConnection? = null
    return try {
        conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 7000
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode in 200..299) {
            val txt = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(txt)
        } else {
            null
        }
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}
