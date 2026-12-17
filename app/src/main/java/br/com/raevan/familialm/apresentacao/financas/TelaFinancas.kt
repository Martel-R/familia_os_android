package br.com.raevan.familialm.apresentacao.financas

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.raevan.familialm.apresentacao.componentes.CartaoResumoFinanceiro
import br.com.raevan.familialm.apresentacao.componentes.DistintivoStatusPagamento
import br.com.raevan.familialm.apresentacao.componentes.formatarMoeda
import br.com.raevan.familialm.apresentacao.componentes.limparObservacaoFinanceira
import br.com.raevan.familialm.apresentacao.componentes.rotuloMesPtBr
import br.com.raevan.familialm.dados.remoto.CartaoOpenFinanceInfo
import br.com.raevan.familialm.dados.remoto.StatusOpenFinanceInfo
import br.com.raevan.familialm.dominio.modelos.*
import br.com.raevan.familialm.nucleo.tema.*
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaFinancas(
    viewModel: FinancasViewModel
) {
    val contexto = LocalContext.current
    val estado by viewModel.estado.collectAsState()
    var exibirDialogoNovaTransacao by remember { mutableStateOf(false) }
    var cofrinhoParaAporte by remember { mutableStateOf<Cofrinho?>(null) }

    val mesAtualBelem = remember { YearMonth.now(ZoneId.of("America/Belem")).toString() }
    val rotuloMes = remember(estado.mesSelecionado) { rotuloMesPtBr(estado.mesSelecionado, curto = false) }
    val rotuloMesCurto = remember(estado.mesSelecionado) { rotuloMesPtBr(estado.mesSelecionado, curto = true) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Finanças • $rotuloMes",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = TextoPrimarioClaro
                            )
                            Text(
                                text = "Open Finance Pluggy & controle mensal da família",
                                fontSize = 12.sp,
                                color = TextoSecundarioClaro
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.sincronizarOpenFinance(atualizarPluggyBancos = false) },
                            enabled = !estado.sincronizandoOpenFinance
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = "Sincronizar Pluggy / UseSecuro",
                                tint = VerdeEsmeralda
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = SuperficieClara)
                )
                HorizontalDivider(thickness = 1.dp, color = BordaClara)
            }
        },
        containerColor = FundoClaro,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { exibirDialogoNovaTransacao = true },
                containerColor = VerdeEsmeralda,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nova Conta / Receita")
            }
        }
    ) { preenchimento ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(preenchimento)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            // 1. Navegador de Mês (< Dezembro de 2026 >)
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SuperficieClara,
                    border = BorderStroke(1.dp, BordaClara),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { viewModel.mudarMes(-1) }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Mês anterior", tint = AzulPrimario)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable { viewModel.voltarMesAtual() }
                        ) {
                            Text(
                                text = rotuloMes,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = TextoPrimarioClaro
                            )
                            if (estado.mesSelecionado == mesAtualBelem) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFFECFDF5)
                                ) {
                                    Text(
                                        text = "Mês Atual",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = VerdeEsmeralda,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = "(voltar p/ hoje)",
                                    fontSize = 11.sp,
                                    color = AzulPrimario,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.mudarMes(1) }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Próximo mês", tint = AzulPrimario)
                        }
                    }
                }
            }

            // 2. Resumo do Mês Selecionado
            item {
                CartaoResumoFinanceiro(
                    saldoLivre = estado.resumo.saldoLivreAlocacao,
                    receitas = estado.resumo.totalReceitas,
                    despesasPendentes = estado.resumo.totalDespesasPendentes,
                    despesasPagas = estado.resumo.totalDespesasPagas,
                    rotuloMesOverride = rotuloMesCurto
                )
            }

            // 3. Card Open Finance — Pluggy & UseSecuro
            item {
                CartaoOpenFinancePluggy(
                    status = estado.statusOpenFinance,
                    sincronizando = estado.sincronizandoOpenFinance,
                    mensagem = estado.mensagemOpenFinance,
                    aoSincronizarRapido = { viewModel.sincronizarOpenFinance(atualizarPluggyBancos = false) },
                    aoAtualizarBancosPluggy = { viewModel.sincronizarOpenFinance(atualizarPluggyBancos = true) },
                    aoAbrirPainelUseSecuro = {
                        runCatching {
                            val url = estado.statusOpenFinance.publicUrl.ifBlank { "https://bank.raevan.com.br" }
                            contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }
                )
            }

            // 4. Abas de visualização
            item {
                ScrollableTabRow(
                    selectedTabIndex = estado.abaSelecionada,
                    edgePadding = 0.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                ) {
                    Tab(
                        selected = estado.abaSelecionada == 0,
                        onClick = { viewModel.selecionarAba(0) },
                        text = { Text("Lançamentos (${estado.transacoes.size})", fontSize = 13.sp) }
                    )
                    Tab(
                        selected = estado.abaSelecionada == 1,
                        onClick = { viewModel.selecionarAba(1) },
                        text = { Text("Contas & Cartões", fontSize = 13.sp) }
                    )
                    Tab(
                        selected = estado.abaSelecionada == 2,
                        onClick = { viewModel.selecionarAba(2) },
                        text = { Text("Assinaturas", fontSize = 13.sp) }
                    )
                    Tab(
                        selected = estado.abaSelecionada == 3,
                        onClick = { viewModel.selecionarAba(3) },
                        text = { Text("Cofrinhos", fontSize = 13.sp) }
                    )
                }
            }

            when (estado.abaSelecionada) {
                0 -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FiltroRapidoFinancas.entries.forEach { f ->
                                    FilterChip(
                                        selected = estado.filtroRapido == f,
                                        onClick = { viewModel.selecionarFiltroRapido(f) },
                                        label = { Text(f.rotulo, fontSize = 12.sp) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = estado.busca,
                                onValueChange = { viewModel.atualizarBusca(it) },
                                placeholder = { Text("Buscar lançamento (ex: Pix, Itaú, Shopee...)", fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                trailingIcon = {
                                    if (estado.busca.isNotBlank()) {
                                        IconButton(onClick = { viewModel.atualizarBusca("") }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Limpar", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    val filtradas = estado.transacoes.filter { tx ->
                        val bateFiltro = when (estado.filtroRapido) {
                            FiltroRapidoFinancas.TODOS -> true
                            FiltroRapidoFinancas.A_PAGAR -> tx.tipo != TipoTransacao.RECEITA && tx.status != StatusPagamento.PAGO
                            FiltroRapidoFinancas.PAGAS -> tx.tipo != TipoTransacao.RECEITA && tx.status == StatusPagamento.PAGO
                            FiltroRapidoFinancas.ENTRADAS -> tx.tipo == TipoTransacao.RECEITA
                        }
                        val bateBusca = estado.busca.isBlank() ||
                            tx.descricao.contains(estado.busca, ignoreCase = true) ||
                            (tx.observacoes?.contains(estado.busca, ignoreCase = true) == true)
                        bateFiltro && bateBusca
                    }

                    if (filtradas.isEmpty() && !estado.carregando) {
                        item {
                            Text(
                                text = "Nenhum lançamento encontrado para $rotuloMes com este filtro.",
                                fontSize = 13.sp,
                                color = TextoSecundarioClaro,
                                modifier = Modifier.padding(vertical = 18.dp)
                            )
                        }
                    } else {
                        items(filtradas.size) { indice ->
                            val tx = filtradas[indice]
                            ItemCardTransacao(
                                transacao = tx,
                                aoAlternarStatus = { viewModel.alternarStatusPagamento(tx.id) },
                                aoExcluir = { viewModel.excluirTransacao(tx.id) }
                            )
                        }
                    }
                }

                1 -> {
                    val saldoTotalContas = estado.contasBancarias.sumOf { it.saldoAtual }
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFECFDF5),
                            border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "🏦 Saldo Consolidado em Contas",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = VerdeEsmeralda
                                    )
                                    Text(
                                        text = "${estado.contasBancarias.size} contas sincronizadas via Pluggy / UseSecuro",
                                        fontSize = 11.sp,
                                        color = TextoSecundarioClaro
                                    )
                                }
                                Text(
                                    text = formatarMoeda(saldoTotalContas),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TextoPrimarioClaro
                                )
                            }
                        }
                    }

                    items(estado.contasBancarias.size) { i ->
                        val conta = estado.contasBancarias[i]
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = SuperficieClara),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(conta.nome, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text(conta.instituicao, fontSize = 12.sp, color = TextoSecundarioClaro)
                                }
                                Text(
                                    text = formatarMoeda(conta.saldoAtual),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = if (conta.saldoAtual >= 0) VerdeEsmeralda else VermelhoAlerta
                                )
                            }
                        }
                    }

                    if (estado.statusOpenFinance.cartoesCredito.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "💳 FATURAS ABERTAS (PLUGGY OPEN FINANCE)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextoSecundarioClaro
                            )
                        }
                        items(estado.statusOpenFinance.cartoesCredito.size) { i ->
                            val cartao: CartaoOpenFinanceInfo = estado.statusOpenFinance.cartoesCredito[i]
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("💳 ${cartao.nome}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("Fatura sincronizada via Pluggy", fontSize = 12.sp, color = TextoSecundarioClaro)
                                    }
                                    Text(
                                        text = formatarMoeda(cartao.faturaAtual),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                        color = LaranjaAcolhedor
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val assinaturas = estado.transacoes.filter { it.tipo == TipoTransacao.ASSINATURA }
                    if (assinaturas.isEmpty() && !estado.carregando) {
                        item {
                            Text(
                                text = "Nenhuma assinatura lançada para $rotuloMes.",
                                fontSize = 13.sp,
                                color = TextoSecundarioClaro,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        }
                    } else {
                        items(assinaturas.size) { indice ->
                            val tx = assinaturas[indice]
                            ItemCardTransacao(
                                transacao = tx,
                                aoAlternarStatus = { viewModel.alternarStatusPagamento(tx.id) },
                                aoExcluir = { viewModel.excluirTransacao(tx.id) }
                            )
                        }
                    }
                }

                3 -> {
                    items(estado.cofrinhos.size) { indice ->
                        val cof = estado.cofrinhos[indice]
                        ItemCardCofrinho(
                            cofrinho = cof,
                            aoFazerAporte = { cofrinhoParaAporte = cof }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (exibirDialogoNovaTransacao) {
        DialogoNovaTransacao(
            aoFechar = { exibirDialogoNovaTransacao = false },
            aoSalvar = { desc, valor, tipo, venc ->
                viewModel.adicionarTransacao(desc, valor, tipo, venc)
                exibirDialogoNovaTransacao = false
            }
        )
    }

    if (cofrinhoParaAporte != null) {
        val cof = cofrinhoParaAporte!!
        var valorTexto by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cofrinhoParaAporte = null },
            title = { Text("Aporte para ${cof.nome}", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Digite o valor para adicionar ao cofrinho:")
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = valorTexto,
                        onValueChange = { valorTexto = it },
                        label = { Text("Valor (R$)") },
                        placeholder = { Text("Ex: 150.00") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val valor = valorTexto.toDoubleOrNull() ?: 0.0
                        if (valor > 0) {
                            viewModel.depositarNoCofrinho(cof.id, valor)
                        }
                        cofrinhoParaAporte = null
                    }
                ) {
                    Text("Confirmar Aporte")
                }
            },
            dismissButton = {
                TextButton(onClick = { cofrinhoParaAporte = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CartaoOpenFinancePluggy(
    status: StatusOpenFinanceInfo,
    sincronizando: Boolean,
    mensagem: String?,
    aoSincronizarRapido: () -> Unit,
    aoAtualizarBancosPluggy: () -> Unit,
    aoAbrirPainelUseSecuro: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SuperficieClara,
        border = BorderStroke(1.dp, AzulPrimario.copy(alpha = 0.24f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountBalance,
                        contentDescription = null,
                        tint = AzulPrimario,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Open Finance • Pluggy & UseSecuro",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = TextoPrimarioClaro
                        )
                        Text(
                            text = if (status.online) {
                                "🟢 Conectado • ${status.totalConexoesPluggy} bancos • Caixa ${formatarMoeda(status.saldoCaixaRemoto)}"
                            } else {
                                "Toque em Sincronizar para atualizar seus bancos"
                            },
                            fontSize = 11.sp,
                            color = TextoSecundarioClaro
                        )
                    }
                }
                TextButton(onClick = aoAbrirPainelUseSecuro) {
                    Text("↗ Bancos", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = aoSincronizarRapido,
                    enabled = !sincronizando,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                    modifier = Modifier.weight(1f)
                ) {
                    if (sincronizando) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sincronizando...", fontSize = 12.sp)
                    } else {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sincronizar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = aoAtualizarBancosPluggy,
                    enabled = !sincronizando,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("⚡ Pluggy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (!mensagem.isNullOrBlank()) {
                Text(
                    text = mensagem,
                    fontSize = 11.sp,
                    color = VerdeEsmeralda,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun ItemCardTransacao(
    transacao: TransacaoFinanceira,
    aoAlternarStatus: () -> Unit,
    aoExcluir: (() -> Unit)? = null
) {
    var confirmarExclusao by remember { mutableStateOf(false) }

    if (confirmarExclusao && aoExcluir != null) {
        AlertDialog(
            onDismissRequest = { confirmarExclusao = false },
            title = { Text("Excluir lançamento?", fontWeight = FontWeight.Bold) },
            text = { Text("Deseja remover '${transacao.descricao}' (${formatarMoeda(transacao.valor)})?") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmarExclusao = false
                        aoExcluir()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VermelhoAlerta)
                ) {
                    Text("Excluir", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmarExclusao = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = transacao.descricao,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Vencimento: ${transacao.dataVencimento}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val obsLimpa = limparObservacaoFinanceira(transacao.observacoes)
                if (!obsLimpa.isNullOrBlank()) {
                    Text(
                        text = obsLimpa,
                        fontSize = 11.sp,
                        color = VerdeEsmeralda,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = (if (transacao.tipo == TipoTransacao.RECEITA) "+" else "-") + formatarMoeda(transacao.valor),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = if (transacao.tipo == TipoTransacao.RECEITA) VerdeEsmeralda else MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier.clickable { aoAlternarStatus() }
                    ) {
                        DistintivoStatusPagamento(transacao.status)
                    }
                    if (aoExcluir != null) {
                        IconButton(
                            onClick = { confirmarExclusao = true },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Excluir lançamento",
                                tint = TextoSecundarioClaro,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ItemCardCofrinho(
    cofrinho: Cofrinho,
    aoFazerAporte: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = cofrinho.nome,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                IconButton(
                    onClick = { aoFazerAporte() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AddCircle,
                        contentDescription = "Fazer Aporte",
                        tint = VerdeEsmeralda
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                progress = { cofrinho.progressoPercentual },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = VerdeEsmeralda,
                trackColor = VerdeEsmeraldaClaro
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Guardado: ${formatarMoeda(cofrinho.saldoAtual)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VerdeEsmeralda
                )
                Text(
                    text = "Meta: ${formatarMoeda(cofrinho.metaValor)}",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun DialogoNovaTransacao(
    aoFechar: () -> Unit,
    aoSalvar: (descricao: String, valor: Double, tipo: TipoTransacao, vencimento: String) -> Unit
) {
    val hojeIso = remember {
        java.time.LocalDate.now(java.time.ZoneId.of("America/Belem")).toString()
    }
    var descricao by remember { mutableStateOf("") }
    var valorTexto by remember { mutableStateOf("") }
    var vencimento by remember { mutableStateOf(hojeIso) }
    var tipo by remember { mutableStateOf(TipoTransacao.DESPESA_VARIAVEL) }

    AlertDialog(
        onDismissRequest = { aoFechar() },
        title = { Text("Novo Lançamento do Mês", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        TipoTransacao.DESPESA_VARIAVEL to "Despesa",
                        TipoTransacao.RECEITA to "Receita",
                        TipoTransacao.ASSINATURA to "Assinatura"
                    ).forEach { (opTipo, rotuloOp) ->
                        FilterChip(
                            selected = tipo == opTipo,
                            onClick = { tipo = opTipo },
                            label = { Text(rotuloOp, fontSize = 12.sp) }
                        )
                    }
                }

                OutlinedTextField(
                    value = descricao,
                    onValueChange = { descricao = it },
                    label = { Text("Descrição da Conta / Receita") },
                    placeholder = { Text("Ex: Conta de Energia") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = valorTexto,
                    onValueChange = { valorTexto = it },
                    label = { Text("Valor (R$)") },
                    placeholder = { Text("Ex: 125.50") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = vencimento,
                    onValueChange = { vencimento = it },
                    label = { Text("Data de Vencimento") },
                    placeholder = { Text("AAAA-MM-DD") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val valor = valorTexto.toDoubleOrNull() ?: 0.0
                    if (descricao.isNotBlank() && valor > 0.0) {
                        aoSalvar(descricao, valor, tipo, vencimento)
                    }
                }
            ) {
                Text("Adicionar")
            }
        },
        dismissButton = {
            TextButton(onClick = { aoFechar() }) {
                Text("Cancelar")
            }
        }
    )
}
