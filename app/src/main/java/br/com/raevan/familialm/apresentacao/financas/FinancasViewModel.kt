package br.com.raevan.familialm.apresentacao.financas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.remoto.StatusOpenFinanceInfo
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.*
import br.com.raevan.familialm.nucleo.di.ProvedorDependencias
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

enum class FiltroRapidoFinancas(val rotulo: String) {
    TODOS("Todos"),
    A_PAGAR("A Pagar"),
    PAGAS("Pagas"),
    ENTRADAS("Entradas")
}

data class EstadoFinancas(
    val carregando: Boolean = false,
    val mesSelecionado: String = YearMonth.now(ZoneId.of("America/Belem")).toString(),
    val resumo: ResumoFinanceiro = ResumoFinanceiro(0.0, 0.0, 0.0, 0.0, 0.0),
    val transacoes: List<TransacaoFinanceira> = emptyList(),
    val contasBancarias: List<ContaBancaria> = emptyList(),
    val cofrinhos: List<Cofrinho> = emptyList(),
    val statusOpenFinance: StatusOpenFinanceInfo = StatusOpenFinanceInfo(),
    val sincronizandoOpenFinance: Boolean = false,
    val mensagemOpenFinance: String? = null,
    val filtroRapido: FiltroRapidoFinancas = FiltroRapidoFinancas.TODOS,
    val busca: String = "",
    val abaSelecionada: Int = 0 // 0: Lançamentos, 1: Contas & Cartões, 2: Assinaturas, 3: Cofrinhos
)

class FinancasViewModel : ViewModel() {
    private val repositorioFinancas = ProvedorDependencias.repositorioFinancas

    private val _estado = MutableStateFlow(EstadoFinancas(carregando = true))
    val estado: StateFlow<EstadoFinancas> = _estado.asStateFlow()
    private var jobObservacao: Job? = null

    init {
        observarDados()
        carregarStatusOpenFinance()
    }

    private fun obterFamiliaAtivaId(): String {
        return runCatching { GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva() }
            .getOrDefault(GerenciadorSessao.DEFAULT_FAMILIA_ID)
            .ifBlank { GerenciadorSessao.DEFAULT_FAMILIA_ID }
    }

    fun observarDados() {
        val mesAlvo = _estado.value.mesSelecionado
        jobObservacao?.cancel()
        jobObservacao = viewModelScope.launch {
            combine(
                repositorioFinancas.obterResumoFinanceiroPorMes(mesAlvo),
                repositorioFinancas.listarTransacoesPorMes(mesAlvo),
                repositorioFinancas.listarContasBancarias(),
                repositorioFinancas.listarCofrinhos()
            ) { resumo, transacoes, contas, cofrinhos ->
                _estado.value.copy(
                    carregando = false,
                    resumo = resumo,
                    transacoes = transacoes,
                    contasBancarias = contas,
                    cofrinhos = cofrinhos
                )
            }.collect { novoEstado ->
                _estado.value = novoEstado
            }
        }
    }

    fun carregarStatusOpenFinance() {
        viewModelScope.launch {
            val st = ClienteMuseApi.obterStatusOpenFinance(obterFamiliaAtivaId())
            _estado.update { it.copy(statusOpenFinance = st) }
        }
    }

    fun sincronizarOpenFinance(atualizarPluggyBancos: Boolean = false) {
        if (_estado.value.sincronizandoOpenFinance) return
        viewModelScope.launch {
            _estado.update {
                it.copy(
                    sincronizandoOpenFinance = true,
                    mensagemOpenFinance = if (atualizarPluggyBancos) {
                        "Consultando bancos no Pluggy e sincronizando lançamentos..."
                    } else {
                        "Sincronizando contas e lançamentos do Pluggy / UseSecuro..."
                    }
                )
            }
            val res = ClienteMuseApi.sincronizarOpenFinance(
                familiaId = obterFamiliaAtivaId(),
                mes = _estado.value.mesSelecionado,
                triggerPluggy = atualizarPluggyBancos
            )
            _estado.update {
                it.copy(
                    sincronizandoOpenFinance = false,
                    mensagemOpenFinance = res.mensagem
                )
            }
            observarDados()
            carregarStatusOpenFinance()
        }
    }

    fun mudarMes(deltaMeses: Long) {
        val atual = runCatching { YearMonth.parse(_estado.value.mesSelecionado) }
            .getOrElse { YearMonth.now(ZoneId.of("America/Belem")) }
        val novo = atual.plusMonths(deltaMeses).toString()
        _estado.update { it.copy(mesSelecionado = novo, carregando = true, mensagemOpenFinance = null) }
        observarDados()
    }

    fun voltarMesAtual() {
        val hojeYm = YearMonth.now(ZoneId.of("America/Belem")).toString()
        if (_estado.value.mesSelecionado == hojeYm) return
        _estado.update { it.copy(mesSelecionado = hojeYm, carregando = true, mensagemOpenFinance = null) }
        observarDados()
    }

    fun selecionarFiltroRapido(filtro: FiltroRapidoFinancas) {
        _estado.update { it.copy(filtroRapido = filtro) }
    }

    fun atualizarBusca(texto: String) {
        _estado.update { it.copy(busca = texto) }
    }

    fun selecionarAba(indice: Int) {
        _estado.update { it.copy(abaSelecionada = indice) }
    }

    fun alternarStatusPagamento(transacaoId: String) {
        viewModelScope.launch {
            repositorioFinancas.alternarStatusPagamento(transacaoId)
            observarDados()
        }
    }

    fun adicionarTransacao(
        descricao: String,
        valor: Double,
        tipo: TipoTransacao,
        vencimento: String
    ) {
        viewModelScope.launch {
            val novaTx = TransacaoFinanceira(
                id = UUID.randomUUID().toString(),
                descricao = descricao,
                valor = valor,
                tipo = tipo,
                dataVencimento = vencimento,
                status = StatusPagamento.PENDENTE
            )
            repositorioFinancas.adicionarTransacao(novaTx)
            observarDados()
        }
    }

    fun depositarNoCofrinho(cofrinhoId: String, valor: Double) {
        viewModelScope.launch {
            repositorioFinancas.depositarCofrinho(cofrinhoId, valor)
            observarDados()
        }
    }

    fun excluirTransacao(transacaoId: String) {
        viewModelScope.launch {
            repositorioFinancas.excluirTransacao(transacaoId)
            observarDados()
        }
    }
}
