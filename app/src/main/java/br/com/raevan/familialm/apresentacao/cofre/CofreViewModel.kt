package br.com.raevan.familialm.apresentacao.cofre

import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.CredencialCofre
import br.com.raevan.familialm.dominio.modelos.NivelCofre
import br.com.raevan.familialm.dominio.modelos.RedeWifiFamiliar
import br.com.raevan.familialm.nucleo.di.ProvedorDependencias
import br.com.raevan.familialm.nucleo.seguranca.CriptografiaZeroKnowledge
import br.com.raevan.familialm.nucleo.seguranca.GerenciadorChaveZeroKnowledge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

data class EstadoCofre(
    val carregando: Boolean = false,
    val processandoZk: Boolean = false,
    val migrandoLegado: Boolean = false,
    val credenciaisBrutas: List<CredencialCofre> = emptyList(),
    val redesWifiBrutas: List<RedeWifiFamiliar> = emptyList(),
    val credenciais: List<CredencialCofre> = emptyList(),
    val redeWifi: RedeWifiFamiliar? = null,
    val redesWifi: List<RedeWifiFamiliar> = emptyList(),
    val idsCredenciaisCriptografadas: Set<String> = emptySet(),
    val idsWifiCriptografados: Set<String> = emptySet(),
    val quantidadeItensLegados: Int = 0,
    val zkConfigurado: Boolean = false,
    val zkDesbloqueado: Boolean = false,
    val saltB64: String = "",
    val iteracoesZk: Int = CriptografiaZeroKnowledge.ITERACOES_PADRAO,
    val verificadorZk: String = "",
    val cofreMasterDesbloqueado: Boolean = false,
    val abaSelecionada: Int = 0, // 0: Compartilhado, 1: Master (Restrito aos Pais), 2: Redes Wi-Fi
    val mensagemAlerta: String? = null
)

class CofreViewModel : ViewModel() {
    private val repositorioCofre = ProvedorDependencias.repositorioCofre

    private val _estado = MutableStateFlow(EstadoCofre(carregando = true))
    val estado: StateFlow<EstadoCofre> = _estado.asStateFlow()

    init {
        sincronizarMetadadosZeroKnowledge()
        observarDados()
        observarSessaoChave()
    }

    private fun obterFamiliaId(): String {
        return try {
            GerenciadorSessao.obterInstancia().obterFamiliaIdAtiva()
                .ifBlank { GerenciadorSessao.DEFAULT_FAMILIA_ID }
        } catch (_: Exception) {
            GerenciadorSessao.DEFAULT_FAMILIA_ID
        }
    }

    private fun obterUsuarioId(): String? {
        return try {
            GerenciadorSessao.obterInstancia().obterUsuarioIdAtivo().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun observarSessaoChave() {
        viewModelScope.launch {
            GerenciadorChaveZeroKnowledge.versaoSessao.collect {
                recalcularVisaoEmMemoria()
            }
        }
    }

    fun sincronizarMetadadosZeroKnowledge() {
        viewModelScope.launch {
            val familiaId = obterFamiliaId()
            val config = ClienteMuseApi.obterConfigSeguranca(familiaId, obterUsuarioId())
            val chaveMemoria = GerenciadorChaveZeroKnowledge.obterChaveSessao(familiaId)
            val chaveValida = chaveMemoria != null && (
                !config.zkConfigurado ||
                    CriptografiaZeroKnowledge.validarChaveComVerificador(chaveMemoria, config.verificadorZk)
                )

            if (chaveMemoria != null && !chaveValida) {
                GerenciadorChaveZeroKnowledge.limparChaveSessao(familiaId)
            }

            _estado.update { atual ->
                atual.copy(
                    zkConfigurado = config.zkConfigurado,
                    zkDesbloqueado = chaveValida,
                    saltB64 = config.saltB64,
                    iteracoesZk = config.iteracoes,
                    verificadorZk = config.verificadorZk
                )
            }
            recalcularVisaoEmMemoria()
        }
    }

    private fun recalcularVisaoEmMemoria(
        brutasCreds: List<CredencialCofre> = _estado.value.credenciaisBrutas,
        brutasWifi: List<RedeWifiFamiliar> = _estado.value.redesWifiBrutas
    ) {
        val familiaId = obterFamiliaId()
        val chaveAtiva = GerenciadorChaveZeroKnowledge.obterChaveSessao(familiaId)
        val desbloqueado = chaveAtiva != null

        val idsCredsE2ee = mutableSetOf<String>()
        var legadosCreds = 0

        val credsVisiveis = brutasCreds.map { cred ->
            val senhaEhE2ee = CriptografiaZeroKnowledge.ehCriptografado(cred.senhaCriptografada)
            val notaEhE2ee = CriptografiaZeroKnowledge.ehCriptografado(cred.notasSeguras)
            if (senhaEhE2ee) idsCredsE2ee.add(cred.id)

            val precisaMigrarSenha = cred.senhaCriptografada.isNotBlank() && !senhaEhE2ee
            val precisaMigrarNota = !cred.notasSeguras.isNullOrBlank() && !notaEhE2ee
            if (precisaMigrarSenha || precisaMigrarNota) {
                legadosCreds++
            }

            val senhaExibicao = if (!senhaEhE2ee) {
                cred.senhaCriptografada
            } else if (chaveAtiva != null) {
                runCatching { CriptografiaZeroKnowledge.descriptografar(cred.senhaCriptografada, chaveAtiva) }
                    .getOrDefault("🔒 Chave incompatível")
            } else {
                "🔒 Criptografada (Desbloqueie a Chave Mestra)"
            }

            val notaExibicao = when {
                cred.notasSeguras.isNullOrBlank() -> cred.notasSeguras
                !notaEhE2ee -> cred.notasSeguras
                chaveAtiva != null -> runCatching {
                    CriptografiaZeroKnowledge.descriptografar(cred.notasSeguras, chaveAtiva)
                }.getOrDefault("🔒 Nota protegida")
                else -> "🔒 Nota criptografada com AES-256-GCM"
            }

            cred.copy(
                senhaCriptografada = senhaExibicao,
                notasSeguras = notaExibicao
            )
        }

        val idsWifiE2ee = mutableSetOf<String>()
        var legadosWifi = 0

        val wifiVisiveis = brutasWifi.map { rede ->
            val ehE2ee = CriptografiaZeroKnowledge.ehCriptografado(rede.senhaRede)
            if (ehE2ee) idsWifiE2ee.add(rede.id)
            if (rede.senhaRede.isNotBlank() && !ehE2ee) {
                legadosWifi++
            }
            val senhaExibicao = if (!ehE2ee) {
                rede.senhaRede
            } else if (chaveAtiva != null) {
                runCatching { CriptografiaZeroKnowledge.descriptografar(rede.senhaRede, chaveAtiva) }
                    .getOrDefault("🔒 Chave incompatível")
            } else {
                "🔒 Protegida (Desbloqueie a Chave Mestra)"
            }
            rede.copy(senhaRede = senhaExibicao)
        }

        _estado.update { atual ->
            atual.copy(
                carregando = false,
                credenciaisBrutas = brutasCreds,
                redesWifiBrutas = brutasWifi,
                credenciais = credsVisiveis,
                redesWifi = wifiVisiveis,
                redeWifi = wifiVisiveis.firstOrNull(),
                idsCredenciaisCriptografadas = idsCredsE2ee,
                idsWifiCriptografados = idsWifiE2ee,
                quantidadeItensLegados = legadosCreds + legadosWifi,
                zkDesbloqueado = desbloqueado,
                zkConfigurado = atual.zkConfigurado || desbloqueado
            )
        }
    }

    fun observarDados() {
        viewModelScope.launch {
            combine(
                repositorioCofre.listarCredenciais(incluirMaster = true),
                repositorioCofre.listarRedesWifiFamilia()
            ) { creds, listaWifi ->
                creds to listaWifi
            }.collect { (creds, listaWifi) ->
                recalcularVisaoEmMemoria(creds, listaWifi)
            }
        }
    }

    fun configurarChaveMestraZk(
        passphrase: String,
        salvarComBiometria: Boolean = true,
        context: Context? = null
    ) {
        val senhaLimpa = passphrase.trim()
        if (senhaLimpa.length < 6) {
            _estado.update {
                it.copy(mensagemAlerta = "A Chave Mestra Zero-Knowledge deve ter pelo menos 6 caracteres.")
            }
            return
        }

        viewModelScope.launch {
            _estado.update { it.copy(processandoZk = true) }
            try {
                val familiaId = obterFamiliaId()
                val setup = withContext(Dispatchers.Default) {
                    CriptografiaZeroKnowledge.criarConfiguracaoInicial(
                        passphrase = senhaLimpa,
                        iteracoes = CriptografiaZeroKnowledge.ITERACOES_PADRAO
                    )
                }

                val campos = JSONObject().apply {
                    put("salt_b64", setup.saltB64)
                    put("iteracoes", setup.iteracoes)
                    put("verificador_zk", setup.verificadorZk)
                }
                val salvo = ClienteMuseApi.salvarConfigMuse(
                    familiaId = familiaId,
                    usuarioId = obterUsuarioId(),
                    ator = "cofre_android",
                    campos = campos
                )
                if (!salvo) {
                    _estado.update {
                        it.copy(
                            processandoZk = false,
                            mensagemAlerta = "Não foi possível sincronizar o verificador Zero-Knowledge no servidor."
                        )
                    }
                    return@launch
                }

                GerenciadorChaveZeroKnowledge.definirChaveSessao(setup.chave, familiaId)
                if (salvarComBiometria && context != null) {
                    GerenciadorChaveZeroKnowledge.salvarChaveProtegidaPorBiometria(context, familiaId, setup.chave)
                }

                _estado.update {
                    it.copy(
                        processandoZk = false,
                        zkConfigurado = true,
                        zkDesbloqueado = true,
                        saltB64 = setup.saltB64,
                        iteracoesZk = setup.iteracoes,
                        verificadorZk = setup.verificadorZk,
                        cofreMasterDesbloqueado = true,
                        mensagemAlerta = "🛡️ Chave Mestra Zero-Knowledge (AES-256-GCM) configurada e sincronizada com a Web!"
                    )
                }
                recalcularVisaoEmMemoria()
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        processandoZk = false,
                        mensagemAlerta = e.message ?: "Erro ao configurar criptografia Zero-Knowledge."
                    )
                }
            }
        }
    }

    fun desbloquearChaveMestraZk(
        passphrase: String,
        salvarComBiometria: Boolean = true,
        context: Context? = null
    ) {
        if (passphrase.isBlank()) {
            _estado.update { it.copy(mensagemAlerta = "Digite a Chave Mestra da Família para desbloquear.") }
            return
        }

        viewModelScope.launch {
            _estado.update { it.copy(processandoZk = true) }
            try {
                val familiaId = obterFamiliaId()
                var salt = _estado.value.saltB64
                var verificador = _estado.value.verificadorZk
                var iter = _estado.value.iteracoesZk

                if (salt.isBlank() || verificador.isBlank()) {
                    val cfg = ClienteMuseApi.obterConfigSeguranca(familiaId, obterUsuarioId())
                    salt = cfg.saltB64
                    verificador = cfg.verificadorZk
                    iter = cfg.iteracoes
                }

                if (salt.isBlank() || verificador.isBlank()) {
                    _estado.update {
                        it.copy(
                            processandoZk = false,
                            zkConfigurado = false,
                            mensagemAlerta = "A família ainda não possui Chave Mestra configurada. Crie uma agora!"
                        )
                    }
                    return@launch
                }

                val chave = withContext(Dispatchers.Default) {
                    CriptografiaZeroKnowledge.verificarEDerivarChave(
                        passphrase = passphrase.trim(),
                        saltB64 = salt,
                        verificadorZk = verificador,
                        iteracoes = iter
                    )
                }

                GerenciadorChaveZeroKnowledge.definirChaveSessao(chave, familiaId)
                if (salvarComBiometria && context != null) {
                    GerenciadorChaveZeroKnowledge.salvarChaveProtegidaPorBiometria(context, familiaId, chave)
                }

                _estado.update {
                    it.copy(
                        processandoZk = false,
                        zkConfigurado = true,
                        zkDesbloqueado = true,
                        saltB64 = salt,
                        iteracoesZk = iter,
                        verificadorZk = verificador,
                        cofreMasterDesbloqueado = true,
                        mensagemAlerta = "🔓 Cofre Zero-Knowledge desbloqueado! Senhas descriptografadas apenas em memória RAM."
                    )
                }
                recalcularVisaoEmMemoria()
            } catch (_: SecurityException) {
                _estado.update {
                    it.copy(
                        processandoZk = false,
                        mensagemAlerta = "❌ Chave Mestra incorreta para o cofre desta família."
                    )
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        processandoZk = false,
                        mensagemAlerta = e.message ?: "Não foi possível validar a Chave Mestra."
                    )
                }
            }
        }
    }

    fun desbloquearChaveComBiometria(activity: FragmentActivity) {
        val familiaId = obterFamiliaId()
        GerenciadorChaveZeroKnowledge.desbloquearComBiometria(
            activity = activity,
            familiaId = familiaId,
            verificadorZkRemoto = _estado.value.verificadorZk.takeIf { it.isNotBlank() },
            aoSucesso = {
                _estado.update {
                    it.copy(
                        zkDesbloqueado = true,
                        cofreMasterDesbloqueado = true,
                        mensagemAlerta = "🔓 Cofre AES-256-GCM desbloqueado via Biometria!"
                    )
                }
                recalcularVisaoEmMemoria()
            },
            aoErro = { erro ->
                _estado.update { it.copy(mensagemAlerta = erro) }
            }
        )
    }

    fun bloquearChaveMestraZk() {
        val familiaId = obterFamiliaId()
        GerenciadorChaveZeroKnowledge.limparChaveSessao(familiaId)
        _estado.update {
            it.copy(
                zkDesbloqueado = false,
                cofreMasterDesbloqueado = false,
                mensagemAlerta = "🔒 Chave Zero-Knowledge removida da memória RAM."
            )
        }
        recalcularVisaoEmMemoria()
    }

    fun blindarSenhasAntigasE2ee() {
        val familiaId = obterFamiliaId()
        val chave = GerenciadorChaveZeroKnowledge.obterChaveSessao(familiaId)
        if (chave == null) {
            _estado.update {
                it.copy(mensagemAlerta = "Desbloqueie a Chave Mestra Zero-Knowledge antes de blindar as senhas antigas.")
            }
            return
        }

        viewModelScope.launch {
            _estado.update { it.copy(migrandoLegado = true) }
            var credenciaisMigradas = 0
            var redesMigradas = 0

            val brutasCreds = _estado.value.credenciaisBrutas
            for (cred in brutasCreds) {
                val senhaPrecisa = cred.senhaCriptografada.isNotBlank() &&
                    !CriptografiaZeroKnowledge.ehCriptografado(cred.senhaCriptografada)
                val notaPrecisa = !cred.notasSeguras.isNullOrBlank() &&
                    !CriptografiaZeroKnowledge.ehCriptografado(cred.notasSeguras)

                if (senhaPrecisa || notaPrecisa) {
                    val credBlindada = cred.copy(
                        senhaCriptografada = if (senhaPrecisa) {
                            CriptografiaZeroKnowledge.criptografar(cred.senhaCriptografada, chave)
                        } else {
                            cred.senhaCriptografada
                        },
                        notasSeguras = if (notaPrecisa && !cred.notasSeguras.isNullOrBlank()) {
                            CriptografiaZeroKnowledge.criptografar(cred.notasSeguras, chave)
                        } else {
                            cred.notasSeguras
                        }
                    )
                    repositorioCofre.atualizarCredencial(credBlindada)
                    credenciaisMigradas++
                }
            }

            val brutasWifi = _estado.value.redesWifiBrutas
            val wifiAtualizadas = brutasWifi.map { rede ->
                if (rede.senhaRede.isNotBlank() && !CriptografiaZeroKnowledge.ehCriptografado(rede.senhaRede)) {
                    redesMigradas++
                    rede.copy(senhaRede = CriptografiaZeroKnowledge.criptografar(rede.senhaRede, chave))
                } else {
                    rede
                }
            }
            if (redesMigradas > 0) {
                repositorioCofre.salvarListaRedesWifiFamilia(wifiAtualizadas)
            }

            _estado.update {
                it.copy(
                    migrandoLegado = false,
                    mensagemAlerta = if (credenciaisMigradas + redesMigradas > 0) {
                        "🛡️ Blindagem concluída! $credenciaisMigradas credencial(is) e $redesMigradas rede(s) Wi-Fi migradas para AES-256-GCM (enc:v1:)."
                    } else {
                        "✅ Todas as senhas e redes Wi-Fi já estão blindadas com AES-256-GCM!"
                    }
                )
            }
            observarDados()
        }
    }

    fun selecionarAba(indice: Int) {
        _estado.update { it.copy(abaSelecionada = indice) }
    }

    fun autenticarCofreMaster(pinCorreto: Boolean) {
        if (pinCorreto) {
            _estado.update { it.copy(cofreMasterDesbloqueado = true, mensagemAlerta = "Cofre Master desbloqueado com sucesso!") }
        } else {
            _estado.update { it.copy(mensagemAlerta = "PIN de segurança incorreto!") }
        }
    }

    fun bloquearCofreMaster() {
        _estado.update { it.copy(cofreMasterDesbloqueado = false) }
    }

    fun adicionarCredencial(
        titulo: String,
        nivel: NivelCofre,
        login: String,
        senha: String,
        url: String?,
        notas: String?
    ) {
        viewModelScope.launch {
            val familiaId = obterFamiliaId()
            val chave = GerenciadorChaveZeroKnowledge.obterChaveSessao(familiaId)
            val senhaFinal = if (chave != null) {
                CriptografiaZeroKnowledge.criptografarSeNecessario(senha, chave)
            } else {
                senha
            }
            val notasFinal = if (chave != null && !notas.isNullOrBlank()) {
                CriptografiaZeroKnowledge.criptografarSeNecessario(notas, chave)
            } else {
                notas
            }

            val novaCred = CredencialCofre(
                id = UUID.randomUUID().toString(),
                titulo = titulo,
                nivel = nivel,
                loginUsuario = login,
                senhaCriptografada = senhaFinal,
                urlAcesso = url,
                notasSeguras = notasFinal
            )
            repositorioCofre.adicionarCredencial(novaCred)
            _estado.update {
                it.copy(
                    mensagemAlerta = if (chave != null) {
                        "🛡️ Credencial criptografada com AES-256-GCM (enc:v1:) e salva no cofre!"
                    } else {
                        "Credencial salva com sucesso!"
                    }
                )
            }
            observarDados()
        }
    }

    fun excluirCredencial(credencialId: String) {
        viewModelScope.launch {
            repositorioCofre.excluirCredencial(credencialId)
            _estado.update { it.copy(mensagemAlerta = "Credencial removida do cofre!") }
            observarDados()
        }
    }

    private fun prepararListaWifiParaPersistencia(listaBase: List<RedeWifiFamiliar>): List<RedeWifiFamiliar> {
        val chave = GerenciadorChaveZeroKnowledge.obterChaveSessao(obterFamiliaId()) ?: return listaBase
        return listaBase.map { rede ->
            if (rede.senhaRede.isNotBlank() && !CriptografiaZeroKnowledge.ehCriptografado(rede.senhaRede)) {
                rede.copy(senhaRede = CriptografiaZeroKnowledge.criptografar(rede.senhaRede, chave))
            } else {
                rede
            }
        }
    }

    fun salvarOuEditarRedeWifi(
        id: String?,
        apelido: String,
        ssid: String,
        senha: String,
        seguranca: String,
        ehVisitantes: Boolean = false
    ) {
        if (ssid.isBlank()) {
            _estado.update { it.copy(mensagemAlerta = "Informe o nome da rede (SSID) do Wi-Fi.") }
            return
        }
        viewModelScope.launch {
            val familiaId = obterFamiliaId()
            val chave = GerenciadorChaveZeroKnowledge.obterChaveSessao(familiaId)
            val senhaPersistir = if (chave != null && senha.trim().isNotBlank()) {
                CriptografiaZeroKnowledge.criptografarSeNecessario(senha.trim(), chave)
            } else {
                senha.trim()
            }

            val novaRedeBruta = RedeWifiFamiliar(
                id = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                apelido = apelido.trim().ifBlank { ssid.trim() },
                nomeRedeSsid = ssid.trim(),
                senhaRede = senhaPersistir,
                tipoSeguranca = seguranca.ifBlank { "WPA2/WPA3" },
                ehRedeVisitantes = ehVisitantes
            )

            val listaBruta = _estado.value.redesWifiBrutas.toMutableList()
            val idx = listaBruta.indexOfFirst {
                (id != null && it.id == id) || it.nomeRedeSsid.equals(novaRedeBruta.nomeRedeSsid, ignoreCase = true)
            }
            if (idx >= 0) {
                listaBruta[idx] = novaRedeBruta
            } else {
                listaBruta.add(novaRedeBruta)
            }
            val listaFinal = prepararListaWifiParaPersistencia(listaBruta)
            repositorioCofre.salvarListaRedesWifiFamilia(listaFinal)

            recalcularVisaoEmMemoria(_estado.value.credenciaisBrutas, listaFinal)
            _estado.update {
                it.copy(
                    mensagemAlerta = if (chave != null) {
                        "🛡️ Rede Wi-Fi '${novaRedeBruta.nomeRedeSsid}' blindada com AES-256-GCM e compartilhada!"
                    } else {
                        "Rede Wi-Fi '${novaRedeBruta.nomeRedeSsid}' salva e compartilhada com a família!"
                    }
                )
            }
        }
    }

    fun excluirRedeWifi(redeId: String) {
        viewModelScope.launch {
            val novaListaBruta = _estado.value.redesWifiBrutas.filterNot { it.id == redeId }
            repositorioCofre.salvarListaRedesWifiFamilia(novaListaBruta)
            recalcularVisaoEmMemoria(_estado.value.credenciaisBrutas, novaListaBruta)
            _estado.update {
                it.copy(mensagemAlerta = "Rede Wi-Fi removida do Cofre da Família.")
            }
        }
    }

    fun importarRedesWifiEmLote(novasRedes: List<RedeWifiFamiliar>) {
        if (novasRedes.isEmpty()) {
            _estado.update {
                it.copy(
                    mensagemAlerta = "Nenhum QR Code de Wi-Fi foi encontrado na(s) imagem(ns). Em Configurações → Wi-Fi → Compartilhar, tire print da tela com o QR Code e selecione aqui!"
                )
            }
            return
        }
        viewModelScope.launch {
            val listaBruta = _estado.value.redesWifiBrutas.toMutableList()
            var adicionadasOuAtualizadas = 0
            for (nova in novasRedes) {
                if (nova.nomeRedeSsid.isBlank()) continue
                val idx = listaBruta.indexOfFirst {
                    it.nomeRedeSsid.equals(nova.nomeRedeSsid, ignoreCase = true)
                }
                if (idx >= 0) {
                    listaBruta[idx] = nova.copy(id = listaBruta[idx].id)
                } else {
                    listaBruta.add(nova)
                }
                adicionadasOuAtualizadas++
            }
            val listaFinal = prepararListaWifiParaPersistencia(listaBruta)
            repositorioCofre.salvarListaRedesWifiFamilia(listaFinal)
            recalcularVisaoEmMemoria(_estado.value.credenciaisBrutas, listaFinal)
            _estado.update {
                it.copy(
                    mensagemAlerta = "✅ $adicionadasOuAtualizadas rede(s) Wi-Fi importada(s) e sincronizada(s) com segurança!"
                )
            }
        }
    }

    fun exibirAlerta(mensagem: String) {
        _estado.update { it.copy(mensagemAlerta = mensagem) }
    }

    fun limparAlerta() {
        _estado.update { it.copy(mensagemAlerta = null) }
    }
}
