package br.com.raevan.familialm.apresentacao.muse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.CacheConversaEv
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.*
import br.com.raevan.familialm.nucleo.seguranca.CriptografiaZeroKnowledge
import br.com.raevan.familialm.nucleo.seguranca.GerenciadorChaveZeroKnowledge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class EstadoTelaMuse(
    val carregando: Boolean = false,
    val enviando: Boolean = false,
    val salvandoConfig: Boolean = false,
    val escopo: EscopoMuse = EscopoMuse.FAMILIA,
    val abaSelecionada: Int = 0,
    val estadoAvatar: EstadoAnimacaoAvatar = EstadoAnimacaoAvatar.IDLE,
    val visao: VisaoGeralMuse = VisaoGeralMuse(),
    val rascunhoMensagem: String = "",
    val chaveZkDesbloqueada: Boolean = false,
    val mensagemFeedback: String? = null,
    val ultimaRespostaParaFalar: String? = null
)

class MuseViewModel : ViewModel() {
    private val _estado = MutableStateFlow(EstadoTelaMuse(carregando = true))
    val estado: StateFlow<EstadoTelaMuse> = _estado.asStateFlow()

    init {
        hidratarCacheInstantaneo()
        observarCacheExterno()
        recarregarDados()
    }

    private fun hidratarCacheInstantaneo() {
        val (fid, uid, _) = obterContextoSessao()
        val escopoAtual = _estado.value.escopo
        val conversasLocais = CacheConversaEv.obterConversas(fid, escopoAtual, uid)
        val rascunhoLocal = CacheConversaEv.obterRascunho(fid, escopoAtual, uid)
        _estado.update {
            it.copy(
                carregando = conversasLocais.isEmpty(),
                rascunhoMensagem = rascunhoLocal,
                visao = it.visao.copy(conversas = conversasLocais)
            )
        }
    }

    private fun observarCacheExterno() {
        viewModelScope.launch {
            CacheConversaEv.versaoAtualizacao.collect {
                val (fid, uid, _) = obterContextoSessao()
                val escopoAtual = _estado.value.escopo
                val sincronizadas = CacheConversaEv.obterConversas(fid, escopoAtual, uid)
                if (sincronizadas.isNotEmpty() && sincronizadas != _estado.value.visao.conversas) {
                    _estado.update { st ->
                        st.copy(visao = st.visao.copy(conversas = sincronizadas))
                    }
                }
            }
        }
    }

    private fun obterContextoSessao(): Triple<String, String?, Pair<String, String>> {
        return try {
            val gs = GerenciadorSessao.obterInstancia()
            val fid = gs.obterFamiliaIdAtiva()
            val uid = gs.obterUsuarioIdAtivo().takeIf { it.isNotBlank() }
            val unome = gs.obterUsuarioNomeAtivo().ifBlank { "Membro" }
            val uperfil = gs.obterUsuarioPerfilAtivo().ifBlank { "pai_admin" }
            Triple(fid, uid, unome to uperfil)
        } catch (_: Throwable) {
            Triple(GerenciadorSessao.DEFAULT_FAMILIA_ID, null, "Membro" to "pai_admin")
        }
    }

    fun selecionarAba(indice: Int) {
        _estado.update { it.copy(abaSelecionada = indice) }
    }

    fun atualizarRascunho(novoTexto: String) {
        val (fid, uid, _) = obterContextoSessao()
        val escopoAtual = _estado.value.escopo
        CacheConversaEv.salvarRascunho(fid, escopoAtual, uid, novoTexto)
        _estado.update { it.copy(rascunhoMensagem = novoTexto) }
    }

    fun alternarEscopo(novoEscopo: EscopoMuse) {
        if (_estado.value.escopo == novoEscopo) return
        val (fid, uid, _) = obterContextoSessao()
        val conversasCache = CacheConversaEv.obterConversas(fid, novoEscopo, uid)
        val rascunhoCache = CacheConversaEv.obterRascunho(fid, novoEscopo, uid)
        _estado.update {
            it.copy(
                escopo = novoEscopo,
                carregando = conversasCache.isEmpty(),
                rascunhoMensagem = rascunhoCache,
                visao = it.visao.copy(conversas = conversasCache)
            )
        }
        recarregarDados()
    }

    fun definirEstadoAvatar(novo: EstadoAnimacaoAvatar) {
        _estado.update { it.copy(estadoAvatar = novo) }
    }

    fun consumirRespostaFala() {
        _estado.update { it.copy(ultimaRespostaParaFalar = null) }
    }

    fun limparFeedback() {
        _estado.update { it.copy(mensagemFeedback = null) }
    }

    fun recarregarDados() {
        viewModelScope.launch {
            val (fid, uid, _) = obterContextoSessao()
            val escopoAtual = _estado.value.escopo
            val visaoRemota = ClienteMuseApi.obterOverviewCompleto(fid, uid, escopoAtual)
            val conversasMescladas = CacheConversaEv.mesclarComServidor(
                familiaId = fid,
                escopo = escopoAtual,
                usuarioId = uid,
                remotas = visaoRemota.conversas
            )
            val zkAtiva = GerenciadorChaveZeroKnowledge.temChaveAtiva(fid)
            _estado.update {
                if (it.escopo != escopoAtual) it
                else it.copy(
                    carregando = false,
                    visao = visaoRemota.copy(conversas = conversasMescladas),
                    chaveZkDesbloqueada = zkAtiva
                )
            }
        }
    }

    fun enviarMensagem(texto: String, superficie: String = "android", falarAoResponder: Boolean = false) {
        val limpa = texto.trim()
        if (limpa.isBlank() || _estado.value.enviando) return
        val (fid, uid, infoUser) = obterContextoSessao()
        val escopoAtual = _estado.value.escopo

        CacheConversaEv.salvarRascunho(fid, escopoAtual, uid, "")

        val msgTemp = MensagemMuse(
            id = "u-${System.currentTimeMillis()}",
            escopo = escopoAtual.valorApi,
            superficie = superficie,
            papel = "user",
            conteudo = limpa
        )
        val listaAposUser = CacheConversaEv.adicionarMensagem(fid, escopoAtual, uid, msgTemp)

        _estado.update {
            it.copy(
                enviando = true,
                rascunhoMensagem = "",
                estadoAvatar = EstadoAnimacaoAvatar.PENSANDO,
                visao = it.visao.copy(conversas = listaAposUser)
            )
        }

        viewModelScope.launch {
            val resp = ClienteMuseApi.conversarComMuse(
                mensagem = limpa,
                familiaId = fid,
                usuarioId = uid,
                usuarioNome = infoUser.first,
                usuarioPerfil = infoUser.second,
                escopo = escopoAtual,
                superficie = superficie,
                modoIa = _estado.value.visao.config.modoIaSoberana
            )

            val msgBot = MensagemMuse(
                id = "a-${System.currentTimeMillis()}",
                escopo = escopoAtual.valorApi,
                superficie = superficie,
                papel = "assistant",
                conteudo = resp.resposta,
                provedorIa = resp.provedorIa,
                piiMascarado = resp.piiMascarado
            )
            val listaAposBot = CacheConversaEv.adicionarMensagem(fid, escopoAtual, uid, msgBot)

            _estado.update {
                it.copy(
                    enviando = false,
                    estadoAvatar = if (resp.criouAprovacao || resp.criouEspaco || resp.criouMissao) {
                        EstadoAnimacaoAvatar.COMEMORANDO
                    } else {
                        EstadoAnimacaoAvatar.IDLE
                    },
                    ultimaRespostaParaFalar = if (falarAoResponder) resp.resposta else null,
                    visao = if (it.escopo == escopoAtual) it.visao.copy(conversas = listaAposBot) else it.visao
                )
            }
            if (resp.criouAprovacao || resp.criouEspaco || resp.criouMissao) {
                recarregarDados()
            }
        }
    }

    fun decidirAprovacao(aprovacaoId: String, aprovar: Boolean) {
        viewModelScope.launch {
            val (fid, _, infoUser) = obterContextoSessao()
            val (ok, msg) = ClienteMuseApi.decidirAprovacao(
                aprovacaoId = aprovacaoId,
                familiaId = fid,
                aprovar = aprovar,
                decididoPor = infoUser.first,
                perfilDecisor = infoUser.second
            )
            _estado.update {
                it.copy(
                    mensagemFeedback = msg,
                    estadoAvatar = if (ok) EstadoAnimacaoAvatar.COMEMORANDO else EstadoAnimacaoAvatar.IDLE
                )
            }
            recarregarDados()
        }
    }

    fun criarMissao(objetivo: String) {
        val limpo = objetivo.trim()
        if (limpo.isBlank()) return
        viewModelScope.launch {
            val (fid, uid, infoUser) = obterContextoSessao()
            ClienteMuseApi.criarMissao(
                familiaId = fid,
                usuarioId = uid,
                escopo = _estado.value.escopo,
                criadoPorNome = infoUser.first,
                titulo = limpo.take(65),
                objetivo = limpo
            )
            _estado.update { it.copy(mensagemFeedback = "🚀 Missão iniciada em 2º plano!") }
            recarregarDados()
        }
    }

    fun criarEspaco(prompt: String, usarE2ee: Boolean) {
        val limpo = prompt.trim()
        if (limpo.isBlank()) return
        viewModelScope.launch {
            val (fid, uid, _) = obterContextoSessao()
            val chave = GerenciadorChaveZeroKnowledge.obterChaveSessao(fid)
            if (usarE2ee && chave == null) {
                _estado.update {
                    it.copy(mensagemFeedback = "🔒 Desbloqueie a Chave Zero-Knowledge antes de criar um Espaço E2EE.")
                }
                return@launch
            }
            val conteudoCifrado = if (usarE2ee && chave != null) {
                val jsonInterno = JSONObject().apply {
                    put("notas", "Espaço E2EE blindado: $limpo")
                }.toString()
                CriptografiaZeroKnowledge.criptografar(jsonInterno, chave)
            } else null

            ClienteMuseApi.criarEspaco(
                familiaId = fid,
                usuarioId = uid,
                escopo = _estado.value.escopo,
                titulo = limpo.take(55),
                icone = "✨",
                corTema = if (_estado.value.escopo == EscopoMuse.PESSOAL) "#6366f1" else "#10b981",
                descricao = limpo,
                prompt = limpo,
                criptografadoE2ee = usarE2ee,
                conteudoE2ee = conteudoCifrado,
                notasPlano = if (usarE2ee) null else limpo
            )
            _estado.update { it.copy(mensagemFeedback = "✨ Espaço inteligente criado!") }
            recarregarDados()
        }
    }

    fun salvarAvatarPersonalizado(novoNome: String, novoAvatar: ConfigAvatarMuse) {
        viewModelScope.launch {
            _estado.update { it.copy(salvandoConfig = true) }
            val (fid, uid, _) = obterContextoSessao()
            val campos = JSONObject()
            if (_estado.value.escopo == EscopoMuse.PESSOAL) {
                campos.put("nome_muse_pessoal", novoNome)
                campos.put("avatar_muse_pessoal", ClienteMuseApi.avatarParaJson(novoAvatar))
            } else {
                campos.put("nome_agente", novoNome)
                campos.put("avatar_config", ClienteMuseApi.avatarParaJson(novoAvatar))
            }
            ClienteMuseApi.salvarConfigMuse(
                familiaId = fid,
                usuarioId = uid,
                campos = campos
            )
            _estado.update {
                it.copy(
                    salvandoConfig = false,
                    estadoAvatar = EstadoAnimacaoAvatar.COMEMORANDO,
                    mensagemFeedback = "🎨 Mascote salvo com sucesso!"
                )
            }
            recarregarDados()
        }
    }

    fun alternarModoIa(novoModo: String) {
        viewModelScope.launch {
            val (fid, uid, _) = obterContextoSessao()
            val campos = JSONObject().apply {
                put("modo_ia_soberana", novoModo)
            }
            ClienteMuseApi.salvarConfigMuse(familiaId = fid, usuarioId = uid, campos = campos)
            recarregarDados()
        }
    }

    fun configurarOuDesbloquearChaveZk(fraseMestra: String) {
        val limpa = fraseMestra.trim()
        if (limpa.isBlank()) return
        viewModelScope.launch {
            val (fid, uid, _) = obterContextoSessao()
            val cfg = _estado.value.visao.config
            if (!cfg.zkConfigurado) {
                val setup = CriptografiaZeroKnowledge.criarConfiguracaoInicial(limpa)
                GerenciadorChaveZeroKnowledge.definirChaveSessao(setup.chave, fid)
                val campos = JSONObject().apply {
                    put("salt_b64", setup.saltB64)
                    put("iteracoes", setup.iteracoes)
                    put("verificador_zk", setup.verificadorZk)
                }
                ClienteMuseApi.salvarConfigMuse(familiaId = fid, usuarioId = uid, campos = campos)
                _estado.update {
                    it.copy(
                        chaveZkDesbloqueada = true,
                        mensagemFeedback = "🛡️ Criptografia Zero-Knowledge AES-256-GCM ativada!"
                    )
                }
                recarregarDados()
            } else {
                try {
                    val chave = CriptografiaZeroKnowledge.verificarEDerivarChave(
                        passphrase = limpa,
                        saltB64 = cfg.saltB64,
                        verificadorZk = cfg.verificadorZk,
                        iteracoes = cfg.iteracoes
                    )
                    GerenciadorChaveZeroKnowledge.definirChaveSessao(chave, fid)
                    _estado.update {
                        it.copy(
                            chaveZkDesbloqueada = true,
                            mensagemFeedback = "🔓 Cofre Zero-Knowledge desbloqueado em memória!"
                        )
                    }
                } catch (_: SecurityException) {
                    _estado.update {
                        it.copy(mensagemFeedback = "❌ Frase Mestra incorreta para esta família.")
                    }
                }
            }
        }
    }

    fun excluirMemoria(memoriaId: String) {
        viewModelScope.launch {
            val (fid, _, _) = obterContextoSessao()
            ClienteMuseApi.excluirMemoriaHardDelete(memoriaId, fid)
            recarregarDados()
        }
    }

    fun executarCryptoShredding() {
        viewModelScope.launch {
            val (fid, uid, infoUser) = obterContextoSessao()
            val escopoAtual = _estado.value.escopo
            val (ok, msg) = ClienteMuseApi.executarCryptoShredding(
                familiaId = fid,
                usuarioId = uid,
                alvo = escopoAtual,
                ator = infoUser.first
            )
            if (ok) {
                CacheConversaEv.limparEscopo(fid, escopoAtual, uid)
            }
            _estado.update {
                it.copy(
                    mensagemFeedback = msg,
                    visao = if (ok) it.visao.copy(conversas = emptyList(), memorias = emptyList()) else it.visao
                )
            }
            recarregarDados()
        }
    }
}
