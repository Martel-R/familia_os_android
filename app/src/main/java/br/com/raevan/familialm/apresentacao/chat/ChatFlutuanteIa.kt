package br.com.raevan.familialm.apresentacao.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.com.raevan.familialm.apresentacao.muse.AvatarMuseAnimado
import br.com.raevan.familialm.apresentacao.muse.MuseViewModel
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import br.com.raevan.familialm.nucleo.tema.*

/**
 * Botão Flutuante unificado da Ev presente em todas as telas do aplicativo.
 * Compartilha exatamente o mesmo MuseViewModel e histórico persistente da aba Ev,
 * impedindo perda de conversa ao alternar entre Finanças, Rotinas, Automação e Painel.
 */
@Composable
fun BotaoChatFlutuanteIa(
    viewModel: MuseViewModel,
    aoAbrirTelaCompleta: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var aberto by remember { mutableStateOf(false) }
    val estado by viewModel.estado.collectAsState()

    val cfg = estado.visao.config
    val avatarAtivo = if (estado.escopo == EscopoMuse.PESSOAL) cfg.avatarMusePessoal else cfg.avatarFamilia
    val nomeAtivo = if (estado.escopo == EscopoMuse.PESSOAL) cfg.nomeMusePessoal else cfg.nomeAgenteFamilia
    val corDestaque = if (estado.escopo == EscopoMuse.PESSOAL) IndigoEvPessoal else VerdeEsmeralda
    val corDestaqueClara = if (estado.escopo == EscopoMuse.PESSOAL) IndigoEvClaro else VerdeEsmeraldaClaro

    val sugestoes = listOf(
        "💡 Apagar a luz",
        "🏠 Como está a casa?",
        "💰 Resumo dos gastos",
        "✅ Tarefas de hoje",
        "🛒 Lista de compras"
    )

    // Pílula flutuante amigável em Tema Claro com Avatar da Ev
    Surface(
        onClick = { aberto = true },
        shape = RoundedCornerShape(50),
        color = SuperficieClara,
        border = BorderStroke(1.5.dp, corDestaque.copy(alpha = 0.35f)),
        shadowElevation = 6.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(corDestaqueClara),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = corDestaque,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = if (estado.enviando) "$nomeAtivo..." else "Falar com $nomeAtivo",
                color = TextoPrimarioClaro,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }

    if (aberto) {
        val listState = rememberLazyListState()
        LaunchedEffect(estado.visao.conversas.size, estado.enviando) {
            val total = estado.visao.conversas.size + (if (estado.enviando) 1 else 0)
            if (total > 0) {
                runCatching { listState.animateScrollToItem(total - 1) }
            }
        }

        Dialog(
            onDismissRequest = { aberto = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = FundoClaro,
                border = BorderStroke(1.dp, BordaClara),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .imePadding()
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.82f)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Cabeçalho Claro e Acolhedor
                    Surface(
                        color = SuperficieClara,
                        shadowElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AvatarMuseAnimado(
                                    config = avatarAtivo,
                                    estado = estado.estadoAvatar,
                                    tamanho = 44.dp
                                )
                                Column {
                                    Text(
                                        text = nomeAtivo,
                                        color = TextoPrimarioClaro,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        text = if (estado.escopo == EscopoMuse.PESSOAL) "👤 Conversa Só Sua • Protegida" else "🏠 Assistente da Casa",
                                        color = corDestaque,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        aberto = false
                                        aoAbrirTelaCompleta()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInFull,
                                        contentDescription = "Abrir tela completa",
                                        tint = TextoSecundarioClaro,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { aberto = false }) {
                                    Icon(Icons.Default.Close, contentDescription = "Fechar", tint = TextoSecundarioClaro)
                                }
                            }
                        }
                    }

                    // Atalhos rápidos amigáveis
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(sugestoes) { sug ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = SuperficieClara,
                                border = BorderStroke(1.dp, BordaClara),
                                modifier = Modifier.clickable {
                                    viewModel.enviarMensagem(sug.substringAfter(" ").ifBlank { sug }, superficie = "android_flutuante")
                                }
                            ) {
                                Text(
                                    text = sug,
                                    fontSize = 12.sp,
                                    color = TextoPrimarioClaro,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    // Lista contínua da conversa com a Ev
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        if (estado.visao.conversas.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = SuperficieClara,
                                    border = BorderStroke(1.dp, BordaClara),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Olá! Sou a $nomeAtivo. Pode me pedir para apagar luzes, anotar um gasto ou ver tarefas da família — nossa conversa continua salva em todas as telas!",
                                        color = TextoSecundarioClaro,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }

                        items(estado.visao.conversas, key = { it.id }) { msg ->
                            BolhaRapidaEv(msg = msg, corDestaque = corDestaque)
                        }

                        if (estado.enviando) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = SuperficieClara,
                                    border = BorderStroke(1.dp, BordaClara)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = corDestaque
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "$nomeAtivo está respondendo...",
                                            fontSize = 12.sp,
                                            color = TextoSecundarioClaro
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Barra de entrada sincronizada com o rascunho global
                    Surface(
                        color = SuperficieClara,
                        border = BorderStroke(1.dp, BordaClara)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = estado.rascunhoMensagem,
                                onValueChange = { viewModel.atualizarRascunho(it) },
                                placeholder = { Text("Escreva para a $nomeAtivo...", fontSize = 13.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = FundoClaro,
                                    unfocusedContainerColor = FundoClaro,
                                    focusedBorderColor = corDestaque,
                                    unfocusedBorderColor = BordaClara
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            FilledIconButton(
                                onClick = {
                                    val enviar = estado.rascunhoMensagem
                                    viewModel.enviarMensagem(enviar, superficie = "android_flutuante")
                                },
                                enabled = !estado.enviando && estado.rascunhoMensagem.isNotBlank(),
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = corDestaque)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Enviar",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BolhaRapidaEv(msg: MensagemMuse, corDestaque: Color) {
    val ehUsuario = msg.papel == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (ehUsuario) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (ehUsuario) 18.dp else 4.dp,
                bottomEnd = if (ehUsuario) 4.dp else 18.dp
            ),
            color = if (ehUsuario) corDestaque else SuperficieClara,
            border = if (ehUsuario) null else BorderStroke(1.dp, BordaClara),
            shadowElevation = if (ehUsuario) 0.dp else 1.dp,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                text = msg.conteudo,
                color = if (ehUsuario) Color.White else TextoPrimarioClaro,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}
