package br.com.raevan.familialm.apresentacao.componentes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.Familia
import br.com.raevan.familialm.dominio.modelos.StatusPagamento
import br.com.raevan.familialm.dominio.modelos.Usuario
import br.com.raevan.familialm.nucleo.di.ProvedorDependencias
import br.com.raevan.familialm.nucleo.tema.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private val FormatadorMoeda = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"))

fun formatarMoeda(valor: Double): String = FormatadorMoeda.format(valor)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarraSuperiorHomeHub(
    usuario: Usuario?,
    titulo: String = "Familia OS",
    familia: Familia? = null,
    aoClicarPerfil: () -> Unit = {},
    aoFamiliaAtualizada: () -> Unit = {}
) {
    var exibirModalFamilia by remember { mutableStateOf(false) }

    val nomeFamiliaExibicao = familia?.nome
        ?: try { GerenciadorSessao.obterInstancia().obterNomeFamiliaAtiva() } catch (_: Exception) { "Minha Família" }
    val codigoConviteExibicao = familia?.codigoConvite?.takeIf { it.isNotBlank() }
        ?: try { GerenciadorSessao.obterInstancia().obterCodigoConviteAtivo() } catch (_: Exception) { "MARTEL" }
    val familiaIdExibicao = familia?.id
        ?: usuario?.familiaId
        ?: try { GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva() } catch (_: Exception) { GerenciadorSessao.DEFAULT_FAMILIA_ID }

    Column {
        TopAppBar(
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = titulo,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextoPrimarioClaro
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = AzulPrimarioClaro.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, AzulPrimario.copy(alpha = 0.22f)),
                            modifier = Modifier.clickable { exibirModalFamilia = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "🏠 $nomeFamiliaExibicao",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AzulPrimario
                                )
                                if (codigoConviteExibicao.isNotBlank()) {
                                    Text(
                                        text = " • $codigoConviteExibicao",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = VerdeEsmeralda
                                    )
                                }
                            }
                        }
                    }
                    if (usuario != null) {
                        Text(
                            text = "Olá, ${usuario.nome} 👋",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextoSecundarioClaro
                        )
                    }
                }
            },
            actions = {
                if (usuario != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "🪙 ${usuario.saldoMoedas}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFFB45309)
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            exibirModalFamilia = true
                            aoClicarPerfil()
                        },
                        shape = CircleShape,
                        color = AzulPrimarioClaro,
                        border = BorderStroke(1.5.dp, AzulPrimario.copy(alpha = 0.35f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = usuario.nome.take(1).uppercase(),
                                color = AzulPrimario,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = SuperficieClara
            )
        )
        HorizontalDivider(thickness = 1.dp, color = BordaClara)
    }

    if (exibirModalFamilia) {
        DialogoEspacoFamiliaMultiTenant(
            familiaId = familiaIdExibicao,
            nomeAtual = nomeFamiliaExibicao,
            codigoConvite = codigoConviteExibicao,
            usuarioId = usuario?.id,
            aoFechar = { exibirModalFamilia = false },
            aoFamiliaAtualizada = {
                exibirModalFamilia = false
                aoFamiliaAtualizada()
            }
        )
    }
}

@Composable
fun DialogoEspacoFamiliaMultiTenant(
    familiaId: String,
    nomeAtual: String,
    codigoConvite: String,
    usuarioId: String?,
    aoFechar: () -> Unit,
    aoFamiliaAtualizada: () -> Unit
) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var novoNomeFamilia by remember(nomeAtual) { mutableStateOf(nomeAtual) }
    var codigoParaVincular by remember { mutableStateOf("") }
    var copiado by remember { mutableStateOf(false) }
    var salvando by remember { mutableStateOf(false) }
    var mensagemFeedback by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = aoFechar,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🏠 Espaço da Família", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Compartilhe o código abaixo para convidar familiares ou gerencie o espaço da sua casa:",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Card do Código de Convite
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AzulPrimario.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AzulPrimario.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "CÓDIGO DE CONVITE DA FAMÍLIA",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = codigoConvite.ifBlank { "MARTEL" },
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = AzulPrimario
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(
                                    onClick = {
                                        val clipboard = contexto.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(
                                            ClipData.newPlainText("Código Família", codigoConvite.ifBlank { "MARTEL" })
                                        )
                                        copiado = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(if (copiado) "✅ Copiado" else "📋 Copiar", fontSize = 11.sp)
                                }
                                IconButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "Entre na nossa família ($nomeAtual) no Familia OS usando o código de convite: ${codigoConvite.ifBlank { "MARTEL" }}\nAcesse: https://familia.martel.page/login"
                                            )
                                        }
                                        contexto.startActivity(Intent.createChooser(intent, "Compartilhar Convite"))
                                    }
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = AzulPrimario)
                                }
                            }
                        }
                    }
                }

                // Editar Nome da Família
                OutlinedTextField(
                    value = novoNomeFamilia,
                    onValueChange = { novoNomeFamilia = it },
                    label = { Text("Nome da Família") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (novoNomeFamilia.isNotBlank() && !salvando) {
                            salvando = true
                            escopo.launch {
                                val ok = ProvedorDependencias.repositorioUsuarios.atualizarNomeFamilia(
                                    familiaId = familiaId,
                                    novoNome = novoNomeFamilia
                                )
                                salvando = false
                                mensagemFeedback = if (ok) "Nome da família atualizado!" else "Nome salvo localmente!"
                                aoFamiliaAtualizada()
                            }
                        }
                    },
                    enabled = !salvando && novoNomeFamilia.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (salvando) "Salvando..." else "Salvar Nome da Família")
                }

                HorizontalDivider()

                // Trocar de Família por Código de Convite
                Text(
                    text = "Entrar em outra Família com Código:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = codigoParaVincular,
                        onValueChange = { codigoParaVincular = it.uppercase() },
                        placeholder = { Text("Ex: SILVA123") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (codigoParaVincular.isNotBlank() && !salvando) {
                                salvando = true
                                escopo.launch {
                                    val fam = ProvedorDependencias.repositorioUsuarios.vincularPorCodigoConvite(
                                        usuarioId = usuarioId ?: "",
                                        codigoConvite = codigoParaVincular
                                    )
                                    salvando = false
                                    if (fam != null) {
                                        mensagemFeedback = "Vinculado à família ${fam.nome}!"
                                        aoFamiliaAtualizada()
                                    } else {
                                        mensagemFeedback = "Código não encontrado."
                                    }
                                }
                            }
                        },
                        enabled = !salvando && codigoParaVincular.isNotBlank()
                    ) {
                        Text("Vincular")
                    }
                }

                mensagemFeedback?.let { msg ->
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VerdeEsmeralda
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = aoFechar) {
                Text("Fechar")
            }
        }
    )
}

fun rotuloMesPtBr(mesYm: String? = null, curto: Boolean = false): String {
    val ym = runCatching {
        if (!mesYm.isNullOrBlank() && mesYm.matches(Regex("^\\d{4}-\\d{2}$"))) {
            java.time.YearMonth.parse(mesYm)
        } else {
            java.time.YearMonth.now(java.time.ZoneId.of("America/Belem"))
        }
    }.getOrElse {
        java.time.YearMonth.now(java.time.ZoneId.of("America/Belem"))
    }
    val nomes = listOf(
        "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
        "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro"
    )
    val nome = nomes.getOrElse(ym.monthValue - 1) { ym.monthValue.toString() }
    return if (curto) "${nome.take(3)}/${ym.year}" else "$nome de ${ym.year}"
}

fun rotuloMesAtualPtBr(curto: Boolean = false): String = rotuloMesPtBr(null, curto)

fun limparObservacaoFinanceira(obs: String?): String? {
    if (obs.isNullOrBlank()) return null
    val temPluggy = obs.contains("SECURO_TX", ignoreCase = true) || obs.contains("Pluggy", ignoreCase = true)
    val temEmail = obs.contains("EMAIL:", ignoreCase = true) || obs.contains("Gmail", ignoreCase = true)
    val limpo = obs
        .replace(Regex("\\[SECURO_TX:[^\\]]+\\]"), "")
        .replace(Regex("\\[EMAIL:[^\\]]+\\]"), "")
        .replace(Regex("\\[FORNECEDOR:[^\\]]+\\]"), "")
        .replace(Regex("\\[THREAD:[^\\]]+\\]"), "")
        .replace(Regex("\\s{2,}"), " ")
        .trim()
    return when {
        limpo.isNotBlank() -> limpo
        temPluggy -> "🏦 Open Finance • Pluggy"
        temEmail -> "📧 Importado do Gmail"
        else -> null
    }
}

@Composable
fun CartaoResumoFinanceiro(
    saldoLivre: Double,
    receitas: Double,
    despesasPendentes: Double,
    modifier: Modifier = Modifier,
    despesasPagas: Double? = null,
    rotuloMesOverride: String? = null,
    aoClicarVerDetalhes: () -> Unit = {}
) {
    val mesCurto = rotuloMesOverride ?: remember { rotuloMesAtualPtBr(curto = true) }
    Surface(
        onClick = aoClicarVerDetalhes,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = SuperficieClara,
        border = BorderStroke(1.dp, BordaClara),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AzulPrimarioClaro.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = "💰 Saldo do Mês • $mesCurto",
                        color = AzulPrimario,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Ver detalhes",
                        color = AzulPrimario,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = "Ver Finanças",
                        tint = AzulPrimario,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            Text(
                text = formatarMoeda(saldoLivre),
                color = TextoPrimarioClaro,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFECFDF5),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Entradas",
                                tint = VerdeEsmeralda,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Entradas",
                                color = VerdeEsmeralda,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = formatarMoeda(receitas),
                            color = TextoPrimarioClaro,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (despesasPagas != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Pagas no Mês",
                                    tint = AzulPrimario,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Pagas",
                                    color = AzulPrimario,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = formatarMoeda(despesasPagas),
                                color = TextoPrimarioClaro,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFFF1F2),
                    border = BorderStroke(1.dp, Color(0xFFFECDD3)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = "Contas a Pagar",
                                tint = VermelhoAlerta,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "A Pagar",
                                color = VermelhoAlerta,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = formatarMoeda(despesasPendentes),
                            color = TextoPrimarioClaro,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DistintivoStatusPagamento(status: StatusPagamento) {
    val (corFundo, corTexto) = when (status) {
        StatusPagamento.PAGO -> Color(0xFFECFDF5) to VerdeEsmeralda
        StatusPagamento.PENDENTE -> Color(0xFFFFF7ED) to LaranjaAcolhedor
        StatusPagamento.ATRASADO -> Color(0xFFFEF2F2) to VermelhoAlerta
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = corFundo
    ) {
        Text(
            text = status.rotulo,
            color = corTexto,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun CartaoItemModulo(
    titulo: String,
    subtitulo: String,
    icone: ImageVector,
    corDestaque: Color,
    modifier: Modifier = Modifier,
    aoClicar: () -> Unit
) {
    Surface(
        onClick = aoClicar,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = SuperficieClara,
        border = BorderStroke(1.dp, BordaClara),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(corDestaque.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icone,
                    contentDescription = titulo,
                    tint = corDestaque,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titulo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextoPrimarioClaro
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitulo,
                    fontSize = 12.sp,
                    color = TextoSecundarioClaro,
                    lineHeight = 17.sp
                )
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(SuperficieVarianteClara),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                    contentDescription = null,
                    tint = TextoSecundarioClaro,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}
