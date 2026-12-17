package br.com.raevan.familialm.apresentacao.painel

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.raevan.familialm.apresentacao.componentes.CartaoItemModulo
import br.com.raevan.familialm.nucleo.atualizacao.DialogoAtualizacaoApp
import br.com.raevan.familialm.nucleo.atualizacao.GerenciadorAtualizacaoApp
import br.com.raevan.familialm.nucleo.atualizacao.InfoVersaoRemota
import br.com.raevan.familialm.nucleo.auto.NotificadorAutoEv
import br.com.raevan.familialm.nucleo.tema.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaMaisModulos(
    aoNavegarParaMuse: () -> Unit = {},
    aoNavegarParaVinculos: () -> Unit = {},
    aoNavegarParaSaude: () -> Unit = {},
    aoNavegarParaUsuarios: () -> Unit = {},
    aoNavegarParaEventos: () -> Unit,
    aoNavegarParaInventario: () -> Unit,
    aoNavegarParaMural: () -> Unit,
    aoNavegarParaAutomacao: () -> Unit,
    aoNavegarParaCompras: () -> Unit,
    aoNavegarParaContatos: () -> Unit,
    aoFazerLogout: () -> Unit
) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val (versaoCodigo, versaoNome) = remember {
        GerenciadorAtualizacaoApp.obterVersaoInstalada(contexto)
    }
    var verificandoUpdate by remember { mutableStateOf(false) }
    var statusUpdate by remember { mutableStateOf<String?>(null) }
    var infoRemotaParaDialogo by remember { mutableStateOf<InfoVersaoRemota?>(null) }
    var exibirDialogoAndroidAuto by remember { mutableStateOf(false) }

    if (exibirDialogoAndroidAuto) {
        AlertDialog(
            onDismissRequest = { exibirDialogoAndroidAuto = false },
            title = {
                Text("🚗 Ev Soberana no Android Auto", fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Agora a Ev usa o motor automotivo MediaBrowserService + Mensagens de Voz (100% compatível com veículos reais mesmo instalado fora da Play Store!). Ela aparece na grade de apps e até em tela dividida ao lado do Waze/Google Maps.",
                        fontSize = 13.sp
                    )
                    Text(
                        text = "✅ Passo Único Obrigatório no Celular (para APKs fora da Play Store):\n1. Toque em 'Abrir Config. Android Auto' abaixo.\n2. Role até o fim e toque 10 vezes em 'Versão' até ativar o Modo Desenvolvedor.\n3. Toque nos 3 pontinhos ⋮ (canto superior direito) > 'Configurações do desenvolvedor' e marque 'Fontes desconhecidas'.\n4. Reconecte o celular ao carro (e confira em 'Personalizar inicializador' se o ícone 'Ev' está marcado).",
                        fontSize = 12.sp,
                        color = TextoPrimarioClaro,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedButton(
                        onClick = {
                            NotificadorAutoEv.enviarMensagemParaCarro(
                                context = contexto,
                                textoEv = "Oi! Estou conectada ao Android Auto. Toque em Responder na tela do carro para falar comigo!"
                            )
                            exibirDialogoAndroidAuto = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("💬 Testar Pop-up de Voz no Carro Agora", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        exibirDialogoAndroidAuto = false
                        runCatching {
                            val intentAa = Intent("com.google.android.projection.gearhead.SETTINGS").apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            contexto.startActivity(intentAa)
                        }.onFailure {
                            runCatching {
                                contexto.startActivity(
                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        }
                    }
                ) {
                    Text("Abrir Config. Android Auto")
                }
            },
            dismissButton = {
                TextButton(onClick = { exibirDialogoAndroidAuto = false }) {
                    Text("Entendi")
                }
            }
        )
    }

    if (infoRemotaParaDialogo != null) {
        DialogoAtualizacaoApp(
            infoRemota = infoRemotaParaDialogo!!,
            versaoInstaladaNome = versaoNome,
            versaoInstaladaCodigo = versaoCodigo,
            aoFechar = { infoRemotaParaDialogo = null }
        )
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Mais Módulos",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                color = TextoPrimarioClaro
                            )
                            Text(
                                text = "Tudo para cuidar da casa e da família",
                                fontSize = 12.sp,
                                color = TextoSecundarioClaro
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = SuperficieClara)
                )
                HorizontalDivider(thickness = 1.dp, color = BordaClara)
            }
        },
        containerColor = FundoClaro
    ) { preenchimento ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(preenchimento)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            item {
                Text(
                    text = "✨ INTELIGÊNCIA & CASA CONECTADA",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextoSecundarioClaro
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "✨ Ev • Assistente da Família & Pessoal",
                    subtitulo = "Converse por voz Turbo, pause/retome músicas e personalize o mascote",
                    icone = Icons.Default.AutoAwesome,
                    corDestaque = VerdeEsmeralda,
                    aoClicar = aoNavegarParaMuse
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "🚗 Ev no Android Auto (Carro)",
                    subtitulo = "Converse com a Ev no painel do carro com pausa/retomada automática da música",
                    icone = Icons.Default.DirectionsCar,
                    corDestaque = AzulPrimario,
                    aoClicar = { exibirDialogoAndroidAuto = true }
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "🔗 Vínculos de Contas (Google & Serviços)",
                    subtitulo = "Conecte Google Agenda/Gmail/Drive, WhatsApp, Ev Externa Live e Outlook ICS",
                    icone = Icons.Default.Link,
                    corDestaque = AzulPrimario,
                    aoClicar = aoNavegarParaVinculos
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Casa Conectada & Segurança",
                    subtitulo = "Luzes, interruptores, sensores e câmeras da residência",
                    icone = Icons.Default.Lightbulb,
                    corDestaque = CorAutomacao,
                    aoClicar = aoNavegarParaAutomacao
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Compras & Leitor de Nota IA",
                    subtitulo = "Fotografe o cupom do mercado para cadastrar todos os itens",
                    icone = Icons.AutoMirrored.Filled.ReceiptLong,
                    corDestaque = CorCompras,
                    aoClicar = aoNavegarParaCompras
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "👨‍👩‍👧‍👦 VIDA EM FAMÍLIA",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextoSecundarioClaro
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Saúde & Medicina Preventiva",
                    subtitulo = "Exames laboratoriais, métricas clínicas e histórico familiar",
                    icone = Icons.Default.Favorite,
                    corDestaque = CorSaude,
                    aoClicar = aoNavegarParaSaude
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Membros & Contas da Família",
                    subtitulo = "Perfis, convites, permissões e saldo de moedas",
                    icone = Icons.Default.People,
                    corDestaque = AzulPrimario,
                    aoClicar = aoNavegarParaUsuarios
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Planejamento de Eventos",
                    subtitulo = "Aniversários, convidados e cotações de festas",
                    icone = Icons.Default.Celebration,
                    corDestaque = CorEventos,
                    aoClicar = aoNavegarParaEventos
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Inventário e Manutenções",
                    subtitulo = "Localização de itens, garantias e prestadores",
                    icone = Icons.Default.Inventory2,
                    corDestaque = CorInventario,
                    aoClicar = aoNavegarParaInventario
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Mural de Conquistas & Fotos",
                    subtitulo = "Linha do tempo de vitórias da família e álbum privado",
                    icone = Icons.Default.EmojiEvents,
                    corDestaque = CorMural,
                    aoClicar = aoNavegarParaMural
                )
            }

            item {
                CartaoItemModulo(
                    titulo = "Agenda de Contatos & Apoio",
                    subtitulo = "Telefones da família, emergência e prestadores de confiança",
                    icone = Icons.Default.Call,
                    corDestaque = CorContatos,
                    aoClicar = aoNavegarParaContatos
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚙️ CONTA & SISTEMA",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextoSecundarioClaro
                )
            }

            item {
                CartaoItemModulo(
                    titulo = if (verificandoUpdate) "Verificando atualizações..." else "Atualizar Aplicativo (v$versaoNome)",
                    subtitulo = statusUpdate ?: "Toque para buscar nova versão e atualizar o app automaticamente",
                    icone = Icons.Default.SystemUpdate,
                    corDestaque = VerdeEsmeralda,
                    aoClicar = {
                        if (!verificandoUpdate) {
                            verificandoUpdate = true
                            statusUpdate = "Consultando servidor de atualizações..."
                            escopo.launch {
                                val remota = GerenciadorAtualizacaoApp.consultarVersaoRemota()
                                verificandoUpdate = false
                                if (remota != null && remota.versionCode > versaoCodigo) {
                                    statusUpdate = "Nova versão v${remota.versionName} disponível!"
                                    infoRemotaParaDialogo = remota
                                } else if (remota != null) {
                                    statusUpdate = "Seu app já está na versão mais recente (v$versaoNome • Build #$versaoCodigo)."
                                } else {
                                    statusUpdate = "Não foi possível consultar o servidor agora."
                                }
                            }
                        }
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = aoFazerLogout,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(imageVector = Icons.Default.ExitToApp, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sair da Conta (Logout)", fontWeight = FontWeight.Bold)
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
