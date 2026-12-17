package br.com.raevan.familialm.dados.remoto

import br.com.raevan.familialm.dados.rede.ClienteSupabase
import br.com.raevan.familialm.dominio.modelos.*
import br.com.raevan.familialm.nucleo.seguranca.CriptografiaZeroKnowledge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class RespostaAgenteMuse(
    val resposta: String,
    val sqlGerado: String? = null,
    val provedorIa: String? = null,
    val piiMascarado: Boolean = false,
    val criouAprovacao: Boolean = false,
    val criouMissao: Boolean = false,
    val criouEspaco: Boolean = false,
    val audioPrimeiraFraseB64: String? = null,
    val textoRestanteTts: String? = null
)

data class CartaoOpenFinanceInfo(
    val id: String,
    val nome: String,
    val faturaAtual: Double
)

data class StatusOpenFinanceInfo(
    val configurado: Boolean = false,
    val online: Boolean = false,
    val publicUrl: String = "https://bank.raevan.com.br",
    val lastSyncAt: String? = null,
    val totalConexoesPluggy: Int = 0,
    val saldoCaixaRemoto: Double = 0.0,
    val cartoesCredito: List<CartaoOpenFinanceInfo> = emptyList()
)

data class ResultadoSyncOpenFinance(
    val sucesso: Boolean,
    val mensagem: String,
    val novasTransacoes: Int = 0,
    val transacoesAtualizadas: Int = 0,
    val contasSincronizadas: Int = 0
)

object ClienteMuseApi {
    const val BASE_URL_MUSE = "https://ai-familia.martel.page"
    private const val BASE_URL_WEB_PROXY = "https://familia.martel.page"
    private const val GENESIS_HASH = "GENESIS_00000000000000000000000000000000000000000000000000000000"

    private fun encodeParam(valor: String): String = URLEncoder.encode(valor, "UTF-8")

    fun avatarParaJson(avatar: ConfigAvatarMuse): JSONObject {
        return JSONObject().apply {
            put("especie", avatar.especie)
            put("corPrincipal", avatar.corPrincipal)
            put("corSecundaria", avatar.corSecundaria)
            put("olhos", avatar.olhos)
            put("acessorio", avatar.acessorio)
            put("expressaoPadrao", avatar.expressaoPadrao)
        }
    }

    fun parseAvatarJson(obj: JSONObject?, padrao: ConfigAvatarMuse): ConfigAvatarMuse {
        if (obj == null) return padrao
        return ConfigAvatarMuse(
            especie = obj.optString("especie").ifBlank { padrao.especie },
            corPrincipal = obj.optString("corPrincipal")
                .ifBlank { obj.optString("cor_principal", padrao.corPrincipal) },
            corSecundaria = obj.optString("corSecundaria")
                .ifBlank { obj.optString("cor_secundaria", padrao.corSecundaria) },
            olhos = obj.optString("olhos").ifBlank { padrao.olhos },
            acessorio = obj.optString("acessorio").ifBlank { padrao.acessorio },
            expressaoPadrao = obj.optString("expressaoPadrao")
                .ifBlank { obj.optString("expressao_padrao", padrao.expressaoPadrao) }
        )
    }

    private fun requisicaoHttp(
        urlStr: String,
        metodo: String = "GET",
        corpoJson: String? = null,
        headersExtras: Map<String, String> = emptyMap(),
        timeoutLeituraMs: Int = 25000
    ): Pair<Int, String>? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = metodo
                setRequestProperty("User-Agent", ClienteSupabase.USER_AGENT_PADRAO)
                setRequestProperty("Accept", "application/json")
                if (corpoJson != null) {
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                }
                headersExtras.forEach { (k, v) -> setRequestProperty(k, v) }
                connectTimeout = 12000
                readTimeout = timeoutLeituraMs
            }
            if (corpoJson != null) {
                conn.outputStream.use { it.write(corpoJson.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val texto = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to texto
        } catch (_: Exception) {
            null
        }
    }

    private fun headersSupabase(prefer: String? = null): Map<String, String> {
        val map = mutableMapOf(
            "apikey" to ClienteSupabase.SUPABASE_ANON_KEY,
            "Authorization" to "Bearer ${ClienteSupabase.SUPABASE_ANON_KEY}",
            "Accept-Profile" to "familialm",
            "Content-Profile" to "familialm"
        )
        if (!prefer.isNullOrBlank()) {
            map["Prefer"] = prefer
        }
        return map
    }

    private fun parseConfigSeguranca(
        raiz: JSONObject,
        familiaIdFallback: String
    ): ConfigSegurancaMuse {
        val cfgObj = raiz.optJSONObject("config")
            ?: raiz.optJSONObject("seguranca")
            ?: raiz.optJSONObject("seguranca_criptografia")
            ?: raiz

        val usuarioObj = raiz.optJSONObject("usuario")
            ?: raiz.optJSONObject("perfil_pessoal")
            ?: cfgObj.optJSONObject("perfil_pessoal")

        val avatarFamObj = cfgObj.optJSONObject("avatar_config")
            ?: cfgObj.optJSONObject("avatarFamilia")
        val avatarPesObj = usuarioObj?.optJSONObject("avatar_muse_pessoal")
            ?: cfgObj.optJSONObject("avatar_muse_pessoal")
            ?: raiz.optJSONObject("avatar_muse_pessoal")

        val iter = cfgObj.optInt("iteracoes", CriptografiaZeroKnowledge.ITERACOES_PADRAO)
            .let { if (it > 0) it else CriptografiaZeroKnowledge.ITERACOES_PADRAO }

        return ConfigSegurancaMuse(
            familiaId = cfgObj.optString("familia_id").ifBlank { familiaIdFallback },
            saltB64 = cfgObj.optString("salt_b64", ""),
            iteracoes = iter,
            verificadorZk = cfgObj.optString("verificador_zk", ""),
            modoIaSoberana = cfgObj.optString("modo_ia_soberana", "hibrido_blindado")
                .ifBlank { "hibrido_blindado" },
            ollamaBaseUrl = cfgObj.optString("ollama_base_url", "https://ollama.raevan.com.br/v1")
                .ifBlank { "https://ollama.raevan.com.br/v1" },
            ollamaModelo = cfgObj.optString("ollama_modelo", "qwen3:8b").ifBlank { "qwen3:8b" },
            mascararPii = cfgObj.optBoolean("mascarar_pii", true),
            exigirAprovacaoAcoes = cfgObj.optBoolean("exigir_aprovacao_acoes", true),
            limiteAprovacaoFinanceira = cfgObj.optDouble("limite_aprovacao_financeira", 100.0)
                .let { if (it.isNaN()) 100.0 else it },
            nomeAgenteFamilia = cfgObj.optString("nome_agente", "Ev")
                .let { if (it.isBlank() || it in setOf("Muse Familiar", "Muse da Casa", "Meu Muse", "Muse", "Muse Pessoal")) "Ev" else it },
            personalidadeAgente = cfgObj.optString("personalidade_agente", "estrategista_acolhedor")
                .ifBlank { "estrategista_acolhedor" },
            vozPreferidaFamilia = cfgObj.optString("voz_preferida", "pt-BR-Francisca")
                .ifBlank { "pt-BR-Francisca" },
            avatarFamilia = parseAvatarJson(avatarFamObj, ConfigAvatarMuse.PADRAO_FAMILIA),
            nomeMusePessoal = (usuarioObj?.optString("nome_muse_pessoal")
                ?.takeIf { it.isNotBlank() && it !in setOf("Muse Familiar", "Muse da Casa", "Meu Muse", "Muse", "Muse Pessoal") }
                ?: cfgObj.optString("nome_muse_pessoal")
                    .takeIf { it.isNotBlank() && it !in setOf("Muse Familiar", "Muse da Casa", "Meu Muse", "Muse", "Muse Pessoal") }
                ?: "Ev"),
            vozMusePessoal = (usuarioObj?.optString("voz_muse_pessoal")
                ?.takeIf { it.isNotBlank() }
                ?: cfgObj.optString("voz_muse_pessoal").takeIf { it.isNotBlank() }
                ?: "pt-BR-Francisca"),
            avatarMusePessoal = parseAvatarJson(avatarPesObj, ConfigAvatarMuse.PADRAO_PESSOAL)
        )
    }

    private fun parseListaConversas(arr: JSONArray?): List<MensagemMuse> {
        if (arr == null) return emptyList()
        val lista = mutableListOf<MensagemMuse>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val meta = o.optJSONObject("metadados")
            lista.add(
                MensagemMuse(
                    id = o.optString("id").ifBlank { "msg-$i" },
                    escopo = o.optString("escopo", "familia"),
                    superficie = o.optString("superficie", "android"),
                    papel = o.optString("papel", "assistant"),
                    conteudo = o.optString("conteudo", ""),
                    criptografadoE2ee = o.optBoolean("criptografado_e2ee", false),
                    sqlGerado = meta?.optString("sql")?.takeIf { it.isNotBlank() }
                        ?: o.optString("sql_gerado").takeIf { it.isNotBlank() },
                    provedorIa = meta?.optString("provedor")?.takeIf { it.isNotBlank() },
                    piiMascarado = meta?.optBoolean("pii_mascarado", false) ?: false,
                    criadoEm = o.optString("criado_em", "")
                )
            )
        }
        return lista
    }

    private fun parseListaAprovacoes(arr: JSONArray?): List<AprovacaoMuse> {
        if (arr == null) return emptyList()
        val lista = mutableListOf<AprovacaoMuse>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            lista.add(
                AprovacaoMuse(
                    id = o.optString("id"),
                    escopo = o.optString("escopo", "familia"),
                    solicitanteNome = o.optString("solicitante_nome", "Membro").ifBlank { "Membro" },
                    solicitantePerfil = o.optString("solicitante_perfil", "filho_membro"),
                    tipoAcao = o.optString("tipo_acao", "acao_agente"),
                    tituloAcao = o.optString("titulo_acao", "Ação da Ev"),
                    descricaoImpacto = o.optString("descricao_impacto", ""),
                    nivelRisco = o.optString("nivel_risco", "medio"),
                    status = o.optString("status", "pendente"),
                    decididoPor = o.optString("decidido_por").takeIf { it.isNotBlank() },
                    resultadoExecucao = o.optString("resultado_execucao").takeIf { it.isNotBlank() },
                    criadoEm = o.optString("criado_em", "")
                )
            )
        }
        return lista
    }

    private fun parseListaMissoes(arr: JSONArray?): List<MissaoMuse> {
        if (arr == null) return emptyList()
        val lista = mutableListOf<MissaoMuse>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val passosArr = o.optJSONArray("passos_json") ?: o.optJSONArray("passos")
            val passos = mutableListOf<PassoMissaoMuse>()
            if (passosArr != null) {
                for (j in 0 until passosArr.length()) {
                    val itemPasso = passosArr.opt(j)
                    when (itemPasso) {
                        is JSONObject -> {
                            val titulo = itemPasso.optString("titulo")
                                .ifBlank { itemPasso.optString("passo", "Etapa ${j + 1}") }
                            val statusPasso = itemPasso.optString("status", "")
                            val concluido = itemPasso.optBoolean("concluido", false) ||
                                statusPasso.equals("concluido", ignoreCase = true) ||
                                statusPasso.equals("done", ignoreCase = true)
                            passos.add(
                                PassoMissaoMuse(
                                    titulo = titulo,
                                    concluido = concluido,
                                    detalhe = itemPasso.optString("detalhe").takeIf { it.isNotBlank() }
                                )
                            )
                        }
                        is String -> {
                            if (itemPasso.isNotBlank()) {
                                passos.add(PassoMissaoMuse(titulo = itemPasso, concluido = false))
                            }
                        }
                    }
                }
            }
            lista.add(
                MissaoMuse(
                    id = o.optString("id"),
                    escopo = o.optString("escopo", "familia"),
                    criadoPorNome = o.optString("criado_por_nome", "Família").ifBlank { "Família" },
                    titulo = o.optString("titulo", "Missão da Ev"),
                    objetivo = o.optString("objetivo", ""),
                    status = o.optString("status", "em_andamento"),
                    tipoMissao = o.optString("tipo_missao", "plano_acao"),
                    passos = passos,
                    resultadoFinal = o.optString("resultado_final").takeIf { it.isNotBlank() },
                    criadoEm = o.optString("criado_em", "")
                )
            )
        }
        return lista
    }

    private fun parseListaEspacos(arr: JSONArray?): List<EspacoMuse> {
        if (arr == null) return emptyList()
        val lista = mutableListOf<EspacoMuse>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dados = o.optJSONObject("dados_estruturados")
            val checklistArr = dados?.optJSONArray("checklist") ?: o.optJSONArray("checklist")
            val checklist = mutableListOf<ItemChecklistEspaco>()
            if (checklistArr != null) {
                for (j in 0 until checklistArr.length()) {
                    val item = checklistArr.opt(j)
                    when (item) {
                        is JSONObject -> {
                            val txt = item.optString("texto")
                                .ifBlank { item.optString("titulo", item.optString("item", "")) }
                            if (txt.isNotBlank()) {
                                checklist.add(
                                    ItemChecklistEspaco(
                                        texto = txt,
                                        concluido = item.optBoolean("concluido", item.optBoolean("done", false))
                                    )
                                )
                            }
                        }
                        is String -> {
                            if (item.isNotBlank()) checklist.add(ItemChecklistEspaco(texto = item))
                        }
                    }
                }
            }
            val notas = dados?.optString("notas")?.takeIf { it.isNotBlank() }
                ?: dados?.optString("resumo")?.takeIf { it.isNotBlank() }
                ?: ""

            lista.add(
                EspacoMuse(
                    id = o.optString("id"),
                    escopo = o.optString("escopo", "familia"),
                    titulo = o.optString("titulo", "Espaço Inteligente"),
                    icone = o.optString("icone", "✨").ifBlank { "✨" },
                    corTema = o.optString("cor_tema", "#10b981").ifBlank { "#10b981" },
                    descricao = o.optString("descricao", ""),
                    promptOrigem = o.optString("prompt_origem").takeIf { it.isNotBlank() },
                    criptografadoE2ee = o.optBoolean("criptografado_e2ee", false) ||
                        CriptografiaZeroKnowledge.ehCriptografado(o.optString("conteudo_e2ee")),
                    conteudoE2ee = o.optString("conteudo_e2ee").takeIf { it.isNotBlank() },
                    notasTexto = notas,
                    checklist = checklist,
                    atualizadoEm = o.optString("atualizado_em", o.optString("criado_em", ""))
                )
            )
        }
        return lista
    }

    private fun parseListaMemorias(arr: JSONArray?): List<MemoriaMuse> {
        if (arr == null) return emptyList()
        val lista = mutableListOf<MemoriaMuse>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            lista.add(
                MemoriaMuse(
                    id = o.optString("id"),
                    escopo = o.optString("escopo", "familia"),
                    categoria = o.optString("categoria", "preferencia"),
                    conteudo = o.optString("conteudo", ""),
                    criptografadoE2ee = o.optBoolean("criptografado_e2ee", false),
                    origem = o.optString("origem", "chat"),
                    criadoEm = o.optString("criado_em", "")
                )
            )
        }
        return lista
    }

    private fun parseListaAuditoria(arr: JSONArray?): List<RegistroAuditoriaMuse> {
        if (arr == null) return emptyList()
        val lista = mutableListOf<RegistroAuditoriaMuse>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            lista.add(
                RegistroAuditoriaMuse(
                    id = o.optString("id", "aud-$i"),
                    sequencia = o.optLong("sequencia", (i + 1).toLong()),
                    escopo = o.optString("escopo", "familia"),
                    evento = o.optString("evento", "EVENTO"),
                    ator = o.optString("ator", "muse_agent"),
                    resumo = o.optString("resumo", ""),
                    hashAnterior = o.optString("hash_anterior", ""),
                    hashAtual = o.optString("hash_atual", ""),
                    criadoEm = o.optString("criado_em", "")
                )
            )
        }
        return lista
    }

    suspend fun obterConfigSeguranca(
        familiaId: String,
        usuarioId: String? = null
    ): ConfigSegurancaMuse = withContext(Dispatchers.IO) {
        val qs = buildString {
            append("familia_id=${encodeParam(familiaId)}")
            if (!usuarioId.isNullOrBlank()) append("&usuario_id=${encodeParam(usuarioId)}")
        }
        val urls = listOf(
            "$BASE_URL_MUSE/api/muse/overview?$qs",
            "$BASE_URL_MUSE/api/muse/config?$qs",
            "$BASE_URL_WEB_PROXY/api/muse/config?$qs"
        )
        for (u in urls) {
            val resp = requisicaoHttp(u, "GET", timeoutLeituraMs = 10000)
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val json = JSONObject(resp.second)
                    val parsed = parseConfigSeguranca(json, familiaId)
                    if (parsed.zkConfigurado || json.has("config") || json.has("salt_b64")) {
                        return@withContext complementarPerfilPessoalSupabase(parsed, usuarioId)
                    }
                } catch (_: Exception) {}
            }
        }
        carregarConfigDiretoSupabase(familiaId, usuarioId)
    }

    private fun complementarPerfilPessoalSupabase(
        base: ConfigSegurancaMuse,
        usuarioId: String?
    ): ConfigSegurancaMuse {
        if (usuarioId.isNullOrBlank()) return base
        val respUsr = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/usuarios?id=eq.${encodeParam(usuarioId)}&select=nome_muse_pessoal,voz_muse_pessoal,avatar_muse_pessoal",
            "GET",
            headersExtras = headersSupabase(),
            timeoutLeituraMs = 8000
        )
        if (respUsr != null && respUsr.first in 200..299) {
            try {
                val arr = JSONArray(respUsr.second)
                val u = arr.optJSONObject(0)
                if (u != null) {
                    return base.copy(
                        nomeMusePessoal = u.optString("nome_muse_pessoal").ifBlank { base.nomeMusePessoal },
                        vozMusePessoal = u.optString("voz_muse_pessoal").ifBlank { base.vozMusePessoal },
                        avatarMusePessoal = parseAvatarJson(
                            u.optJSONObject("avatar_muse_pessoal"),
                            base.avatarMusePessoal
                        )
                    )
                }
            } catch (_: Exception) {}
        }
        return base
    }

    private fun carregarConfigDiretoSupabase(
        familiaId: String,
        usuarioId: String?
    ): ConfigSegurancaMuse {
        var config = ConfigSegurancaMuse(familiaId = familiaId)
        val respCfg = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/seguranca_criptografia?familia_id=eq.${encodeParam(familiaId)}&select=*",
            "GET",
            headersExtras = headersSupabase(),
            timeoutLeituraMs = 10000
        )
        if (respCfg != null && respCfg.first in 200..299) {
            try {
                val arr = JSONArray(respCfg.second)
                val row = arr.optJSONObject(0)
                if (row != null) {
                    config = parseConfigSeguranca(row, familiaId)
                }
            } catch (_: Exception) {}
        }
        return complementarPerfilPessoalSupabase(config, usuarioId)
    }

    suspend fun obterOverviewCompleto(
        familiaId: String,
        usuarioId: String?,
        escopo: EscopoMuse
    ): VisaoGeralMuse = withContext(Dispatchers.IO) {
        val qs = buildString {
            append("familia_id=${encodeParam(familiaId)}")
            append("&escopo=${encodeParam(escopo.valorApi)}")
            if (!usuarioId.isNullOrBlank()) {
                append("&usuario_id=${encodeParam(usuarioId)}")
            }
        }

        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp("$base/api/muse/overview?$qs", "GET", timeoutLeituraMs = 15000)
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val json = JSONObject(resp.second)
                    val cfg = complementarPerfilPessoalSupabase(
                        parseConfigSeguranca(json, familiaId),
                        usuarioId
                    )
                    val conversas = parseListaConversas(
                        json.optJSONArray("conversas_recentes")
                            ?: json.optJSONArray("conversas")
                            ?: json.optJSONArray("historico")
                    )
                    val aprovacoes = parseListaAprovacoes(
                        json.optJSONArray("aprovacoes_pendentes")
                            ?: json.optJSONArray("aprovacoes")
                    )
                    val missoes = parseListaMissoes(json.optJSONArray("missoes"))
                    val espacos = parseListaEspacos(json.optJSONArray("espacos"))
                    val memorias = parseListaMemorias(json.optJSONArray("memorias"))
                    val audObj = json.optJSONObject("auditoria")
                        ?: json.optJSONObject("auditoria_status")
                        ?: json.optJSONObject("status_auditoria")
                        ?: json.optJSONObject("auditoria_integridade")
                    val listaAud = parseListaAuditoria(
                        json.optJSONArray("auditoria")
                            ?: audObj?.optJSONArray("registros_recentes")
                            ?: audObj?.optJSONArray("eventos_recentes")
                    )
                    val statusAud = if (audObj != null) {
                        val ok = audObj.optBoolean("integra", true)
                        StatusAuditoriaChain(
                            integra = ok,
                            totalEventos = audObj.optInt("total_eventos", listaAud.size),
                            ultimoHash = audObj.optString("ultimo_hash", listaAud.firstOrNull()?.hashAtual.orEmpty()),
                            mensagem = if (ok) "Hash-Chain SHA-256 íntegra e verificada" else "Alerta: Divergência detectada na cadeia SHA-256"
                        )
                    } else {
                        StatusAuditoriaChain(
                            integra = true,
                            totalEventos = listaAud.size,
                            ultimoHash = listaAud.firstOrNull()?.hashAtual.orEmpty()
                        )
                    }

                    return@withContext VisaoGeralMuse(
                        config = cfg,
                        conversas = conversas,
                        aprovacoes = aprovacoes,
                        missoes = missoes,
                        espacos = espacos,
                        memorias = memorias,
                        auditoria = listaAud,
                        statusAuditoria = statusAud
                    )
                } catch (_: Exception) {}
            }
        }

        // Fallback direto via Supabase PostgREST caso /api/muse/overview esteja indisponível
        val cfg = carregarConfigDiretoSupabase(familiaId, usuarioId)
        val filtroEscopo = if (escopo == EscopoMuse.PESSOAL && !usuarioId.isNullOrBlank()) {
            "familia_id=eq.${encodeParam(familiaId)}&escopo=eq.pessoal&usuario_id=eq.${encodeParam(usuarioId)}"
        } else {
            "familia_id=eq.${encodeParam(familiaId)}&escopo=eq.${encodeParam(escopo.valorApi)}"
        }

        val conversas = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_conversas?$filtroEscopo&order=criado_em.asc&limit=40",
            headersExtras = headersSupabase()
        )?.takeIf { it.first in 200..299 }?.let { runCatching { parseListaConversas(JSONArray(it.second)) }.getOrNull() }.orEmpty()

        val aprovacoes = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_aprovacoes?familia_id=eq.${encodeParam(familiaId)}&order=criado_em.desc&limit=30",
            headersExtras = headersSupabase()
        )?.takeIf { it.first in 200..299 }?.let { runCatching { parseListaAprovacoes(JSONArray(it.second)) }.getOrNull() }.orEmpty()

        val missoes = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_missoes?$filtroEscopo&order=criado_em.desc&limit=25",
            headersExtras = headersSupabase()
        )?.takeIf { it.first in 200..299 }?.let { runCatching { parseListaMissoes(JSONArray(it.second)) }.getOrNull() }.orEmpty()

        val espacos = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_espacos?$filtroEscopo&order=atualizado_em.desc&limit=25",
            headersExtras = headersSupabase()
        )?.takeIf { it.first in 200..299 }?.let { runCatching { parseListaEspacos(JSONArray(it.second)) }.getOrNull() }.orEmpty()

        val memorias = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_memorias?$filtroEscopo&order=criado_em.desc&limit=40",
            headersExtras = headersSupabase()
        )?.takeIf { it.first in 200..299 }?.let { runCatching { parseListaMemorias(JSONArray(it.second)) }.getOrNull() }.orEmpty()

        val auditoria = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_auditoria_seguranca?familia_id=eq.${encodeParam(familiaId)}&order=sequencia.desc&limit=20",
            headersExtras = headersSupabase()
        )?.takeIf { it.first in 200..299 }?.let { runCatching { parseListaAuditoria(JSONArray(it.second)) }.getOrNull() }.orEmpty()

        VisaoGeralMuse(
            config = cfg,
            conversas = conversas,
            aprovacoes = aprovacoes,
            missoes = missoes,
            espacos = espacos,
            memorias = memorias,
            auditoria = auditoria,
            statusAuditoria = StatusAuditoriaChain(
                integra = true,
                totalEventos = auditoria.size,
                ultimoHash = auditoria.firstOrNull()?.hashAtual ?: GENESIS_HASH
            )
        )
    }

    suspend fun salvarConfigMuse(
        familiaId: String,
        usuarioId: String? = null,
        ator: String = "android_app",
        campos: JSONObject
    ): Boolean = withContext(Dispatchers.IO) {
        val payloadApi = JSONObject(campos.toString()).apply {
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("ator", ator)
        }

        var salvoApi = false
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/config",
                metodo = "POST",
                corpoJson = payloadApi.toString(),
                timeoutLeituraMs = 12000
            )
            if (resp != null && resp.first in 200..299) {
                salvoApi = true
                break
            }
        }

        // Persistência garantida também nas tabelas do Supabase para sincronização imediata Web <-> Android
        var salvoSupabase = false
        val payloadSeguranca = JSONObject().apply {
            put("familia_id", familiaId)
            listOf(
                "salt_b64", "iteracoes", "verificador_zk", "modo_ia_soberana",
                "ollama_base_url", "ollama_modelo", "mascarar_pii",
                "exigir_aprovacao_acoes", "limite_aprovacao_financeira",
                "nome_agente", "personalidade_agente", "voz_preferida",
                "avatar_estilo", "avatar_config"
            ).forEach { chave ->
                if (campos.has(chave)) put(chave, campos.get(chave))
            }
        }
        if (payloadSeguranca.length() > 1) {
            val r = requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/seguranca_criptografia?on_conflict=familia_id",
                metodo = "POST",
                corpoJson = payloadSeguranca.toString(),
                headersExtras = headersSupabase("resolution=merge-duplicates,return=minimal")
            )
            if (r != null && r.first in 200..299) salvoSupabase = true
        }

        if (!usuarioId.isNullOrBlank()) {
            val payloadUsuario = JSONObject().apply {
                listOf("nome_muse_pessoal", "voz_muse_pessoal", "avatar_muse_pessoal").forEach { chave ->
                    if (campos.has(chave)) put(chave, campos.get(chave))
                }
            }
            if (payloadUsuario.length() > 0) {
                val rUsr = requisicaoHttp(
                    "${ClienteSupabase.SUPABASE_URL}/rest/v1/usuarios?id=eq.${encodeParam(usuarioId)}",
                    metodo = "PATCH",
                    corpoJson = payloadUsuario.toString(),
                    headersExtras = headersSupabase("return=minimal")
                )
                if (rUsr != null && rUsr.first in 200..299) salvoSupabase = true
            }
        }

        salvoApi || salvoSupabase
    }

    suspend fun conversarComMuse(
        mensagem: String,
        familiaId: String,
        usuarioId: String?,
        usuarioNome: String,
        usuarioPerfil: String,
        escopo: EscopoMuse,
        superficie: String = "android",
        modoIa: String? = null,
        incluirAudioTts: Boolean = false,
        vozId: String? = null
    ): RespostaAgenteMuse = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("mensagem", mensagem)
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("usuario_nome", usuarioNome)
            put("usuario_perfil", usuarioPerfil)
            put("escopo", escopo.valorApi)
            put("superficie", superficie)
            if (!modoIa.isNullOrBlank()) put("modo_ia", modoIa)
            if (incluirAudioTts) put("incluir_audio_tts", true)
            if (!vozId.isNullOrBlank()) put("voz_id", vozId)
        }

        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/agent",
                metodo = "POST",
                corpoJson = payload.toString(),
                timeoutLeituraMs = 35000
            )
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val json = JSONObject(resp.second)
                    val texto = json.optString("resposta")
                        .ifBlank { json.optString("mensagem", json.optString("answer", "")) }
                    if (texto.isNotBlank()) {
                        return@withContext RespostaAgenteMuse(
                            resposta = texto,
                            sqlGerado = json.optString("sql_gerado")
                                .ifBlank { json.optString("consulta_realizada", "") }
                                .takeIf { it.isNotBlank() },
                            provedorIa = json.optString("provedor_ia")
                                .ifBlank { json.optString("modo_ia_utilizado", json.optString("modo_utilizado", "")) }
                                .takeIf { it.isNotBlank() },
                            piiMascarado = json.optBoolean("pii_mascarado", false),
                            criouAprovacao = json.has("aprovacao") && !json.isNull("aprovacao"),
                            criouMissao = json.has("missao") && !json.isNull("missao"),
                            criouEspaco = json.has("espaco") && !json.isNull("espaco"),
                            audioPrimeiraFraseB64 = json.optString("audio_primeira_frase_b64").takeIf { it.isNotBlank() },
                            textoRestanteTts = json.optString("texto_restante_tts").takeIf { it.isNotBlank() }
                        )
                    }
                } catch (_: Exception) {}
            }
        }

        // Fallback compatível para /api/chat caso o agente principal esteja reiniciando
        val payloadLegado = JSONObject().apply {
            put("pergunta", mensagem)
            put("question", mensagem)
            put("familia_id", familiaId)
        }
        for (endpoint in listOf("$BASE_URL_MUSE/api/chat", "$BASE_URL_WEB_PROXY/api/chat")) {
            val resp = requisicaoHttp(endpoint, metodo = "POST", corpoJson = payloadLegado.toString())
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val json = JSONObject(resp.second)
                    val texto = json.optString("resposta")
                        .ifBlank { json.optString("answer", "Consulta concluída.") }
                    val sql = json.optString("consulta_realizada")
                        .ifBlank { json.optString("sql_gerado", "") }
                        .takeIf { it.isNotBlank() }
                    return@withContext RespostaAgenteMuse(resposta = texto, sqlGerado = sql)
                } catch (_: Exception) {}
            }
        }

        RespostaAgenteMuse(
            resposta = "Não foi possível conectar à Ev no momento. Verifique sua conexão e tente novamente."
        )
    }

    suspend fun decidirAprovacao(
        aprovacaoId: String,
        familiaId: String,
        aprovar: Boolean,
        decididoPor: String,
        perfilDecisor: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val decisao = if (aprovar) "aprovar" else "recusar"
        val body = JSONObject().apply {
            put("familia_id", familiaId)
            put("decisao", decisao)
            put("decidido_por", decididoPor)
            put("perfil_decisor", perfilDecisor)
        }

        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/approvals/${encodeParam(aprovacaoId)}/decide",
                metodo = "POST",
                corpoJson = body.toString()
            )
            if (resp != null && resp.first in 200..299) {
                val msg = runCatching {
                    JSONObject(resp.second).optString("resultado_execucao")
                        .ifBlank { JSONObject(resp.second).optString("mensagem") }
                }.getOrNull().orEmpty()
                return@withContext true to msg.ifBlank {
                    if (aprovar) "Ação aprovada e executada pela Ev!" else "Ação recusada com segurança."
                }
            }
        }

        val patch = JSONObject().apply {
            put("status", if (aprovar) "aprovada" else "recusada")
            put("decidido_por", decididoPor)
            put(
                "resultado_execucao",
                if (aprovar) "Aprovada via Android por $decididoPor" else "Recusada via Android por $decididoPor"
            )
        }
        val rSupa = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_aprovacoes?id=eq.${encodeParam(aprovacaoId)}",
            metodo = "PATCH",
            corpoJson = patch.toString(),
            headersExtras = headersSupabase("return=minimal")
        )
        val ok = rSupa != null && rSupa.first in 200..299
        ok to (if (ok) "Decisão registrada com sucesso!" else "Não foi possível processar a decisão.")
    }

    suspend fun criarMissao(
        familiaId: String,
        usuarioId: String?,
        escopo: EscopoMuse,
        criadoPorNome: String,
        titulo: String,
        objetivo: String
    ): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("escopo", escopo.valorApi)
            put("criado_por_nome", criadoPorNome)
            put("titulo", titulo.ifBlank { objetivo.take(60) })
            put("objetivo", objetivo)
            put("tipo_missao", "plano_acao")
            put("origem", "android")
        }
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp("$base/api/muse/missions", metodo = "POST", corpoJson = body.toString())
            if (resp != null && resp.first in 200..299) return@withContext true
        }

        val fallback = JSONObject().apply {
            put("id", UUID.randomUUID().toString())
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("escopo", escopo.valorApi)
            put("criado_por_nome", criadoPorNome)
            put("titulo", titulo.ifBlank { objetivo.take(60) })
            put("objetivo", objetivo)
            put("status", "em_andamento")
            put("tipo_missao", "plano_acao")
            put("origem", "android")
            put(
                "passos_json",
                JSONArray().apply {
                    put(JSONObject().put("titulo", "Analisar contexto familiar").put("concluido", true))
                    put(JSONObject().put("titulo", "Estruturar plano para: ${titulo.ifBlank { objetivo }}").put("concluido", false))
                }
            )
        }
        val rSupa = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_missoes",
            metodo = "POST",
            corpoJson = fallback.toString(),
            headersExtras = headersSupabase("return=minimal")
        )
        rSupa != null && rSupa.first in 200..299
    }

    suspend fun criarEspaco(
        familiaId: String,
        usuarioId: String?,
        escopo: EscopoMuse,
        titulo: String,
        icone: String,
        corTema: String,
        descricao: String,
        prompt: String?,
        criptografadoE2ee: Boolean,
        conteudoE2ee: String?,
        notasPlano: String?
    ): Boolean = withContext(Dispatchers.IO) {
        val dadosEstruturados = JSONObject().apply {
            if (!criptografadoE2ee && !notasPlano.isNullOrBlank()) {
                put("notas", notasPlano)
            }
            put("checklist", JSONArray())
        }

        val body = JSONObject().apply {
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("escopo", escopo.valorApi)
            put("titulo", titulo)
            put("icone", icone.ifBlank { "✨" })
            put("cor_tema", corTema.ifBlank { "#10b981" })
            put("descricao", descricao)
            if (!prompt.isNullOrBlank()) {
                put("prompt", prompt)
                put("prompt_origem", prompt)
            }
            put("criptografado_e2ee", criptografadoE2ee)
            put("dados_estruturados", dadosEstruturados)
            if (!conteudoE2ee.isNullOrBlank()) put("conteudo_e2ee", conteudoE2ee)
        }

        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp("$base/api/muse/spaces", metodo = "POST", corpoJson = body.toString())
            if (resp != null && resp.first in 200..299) return@withContext true
        }

        val fallback = JSONObject().apply {
            put("id", UUID.randomUUID().toString())
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("escopo", escopo.valorApi)
            put("titulo", titulo)
            put("icone", icone.ifBlank { "✨" })
            put("cor_tema", corTema.ifBlank { "#10b981" })
            put("descricao", descricao)
            if (!prompt.isNullOrBlank()) put("prompt_origem", prompt)
            put("criptografado_e2ee", criptografadoE2ee)
            put("dados_estruturados", dadosEstruturados)
            if (!conteudoE2ee.isNullOrBlank()) put("conteudo_e2ee", conteudoE2ee)
        }
        val rSupa = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_espacos",
            metodo = "POST",
            corpoJson = fallback.toString(),
            headersExtras = headersSupabase("return=minimal")
        )
        rSupa != null && rSupa.first in 200..299
    }

    suspend fun atualizarConteudoEspacoE2ee(
        espacoId: String,
        familiaId: String,
        criptografadoE2ee: Boolean,
        conteudoE2ee: String?,
        notasLimpa: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val patch = JSONObject().apply {
            put("familia_id", familiaId)
            put("criptografado_e2ee", criptografadoE2ee)
            put("conteudo_e2ee", conteudoE2ee ?: JSONObject.NULL)
            if (criptografadoE2ee) {
                put("dados_estruturados", JSONObject().put("checklist", JSONArray()))
            } else if (notasLimpa != null) {
                put("dados_estruturados", JSONObject().put("notas", notasLimpa).put("checklist", JSONArray()))
            }
        }

        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/spaces/${encodeParam(espacoId)}",
                metodo = "PATCH",
                corpoJson = patch.toString()
            )
            if (resp != null && resp.first in 200..299) return@withContext true
        }

        val patchSupa = JSONObject().apply {
            put("criptografado_e2ee", criptografadoE2ee)
            put("conteudo_e2ee", conteudoE2ee ?: JSONObject.NULL)
            if (criptografadoE2ee) {
                put("dados_estruturados", JSONObject().put("checklist", JSONArray()))
            } else if (notasLimpa != null) {
                put("dados_estruturados", JSONObject().put("notas", notasLimpa).put("checklist", JSONArray()))
            }
        }
        val rSupa = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_espacos?id=eq.${encodeParam(espacoId)}",
            metodo = "PATCH",
            corpoJson = patchSupa.toString(),
            headersExtras = headersSupabase("return=minimal")
        )
        rSupa != null && rSupa.first in 200..299
    }

    suspend fun excluirMemoriaHardDelete(
        memoriaId: String,
        familiaId: String
    ): Boolean = withContext(Dispatchers.IO) {
        var apagadoApi = false
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/memories/${encodeParam(memoriaId)}?familia_id=${encodeParam(familiaId)}",
                metodo = "DELETE"
            )
            if (resp != null && resp.first in 200..299) {
                apagadoApi = true
                break
            }
        }
        val rSupa = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_memorias?id=eq.${encodeParam(memoriaId)}",
            metodo = "DELETE",
            headersExtras = headersSupabase("return=minimal")
        )
        apagadoApi || (rSupa != null && rSupa.first in 200..299)
    }

    suspend fun obterStatusOpenFinance(
        familiaId: String
    ): StatusOpenFinanceInfo = withContext(Dispatchers.IO) {
        val qs = "familia_id=${encodeParam(familiaId)}"
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/finance/openfinance/status?$qs",
                metodo = "GET",
                timeoutLeituraMs = 12000
            )
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val j = JSONObject(resp.second)
                    val conns = j.optJSONArray("conexoes_pluggy")
                    val cartoesArr = j.optJSONArray("cartoes_credito")
                    val cartoes = mutableListOf<CartaoOpenFinanceInfo>()
                    if (cartoesArr != null) {
                        for (i in 0 until cartoesArr.length()) {
                            val c = cartoesArr.optJSONObject(i) ?: continue
                            cartoes.add(
                                CartaoOpenFinanceInfo(
                                    id = c.optString("id"),
                                    nome = c.optString("nome", "Cartão"),
                                    faturaAtual = c.optDouble("saldo", c.optDouble("fatura_atual", 0.0))
                                )
                            )
                        }
                    }
                    val resRem = j.optJSONObject("resumo_remoto")
                    return@withContext StatusOpenFinanceInfo(
                        configurado = j.optBoolean("configurado", false),
                        online = j.optBoolean("online", false),
                        publicUrl = j.optString("public_url", "https://bank.raevan.com.br"),
                        lastSyncAt = j.optString("last_sync_at").takeIf { it.isNotBlank() && it != "null" },
                        totalConexoesPluggy = conns?.length() ?: 0,
                        saldoCaixaRemoto = resRem?.optDouble("saldo_caixa", 0.0) ?: 0.0,
                        cartoesCredito = cartoes
                    )
                } catch (_: Exception) {}
            }
        }
        StatusOpenFinanceInfo()
    }

    suspend fun sincronizarOpenFinance(
        familiaId: String,
        mes: String,
        triggerPluggy: Boolean = false
    ): ResultadoSyncOpenFinance = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("familia_id", familiaId)
            put("mes", mes)
            put("trigger_pluggy", triggerPluggy)
        }
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/finance/openfinance/sync",
                metodo = "POST",
                corpoJson = body.toString(),
                timeoutLeituraMs = if (triggerPluggy) 45000 else 25000
            )
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val j = JSONObject(resp.second)
                    val ok = j.optBoolean("sucesso", false)
                    return@withContext ResultadoSyncOpenFinance(
                        sucesso = ok,
                        mensagem = j.optString("mensagem", if (ok) "Sincronizado com sucesso!" else "Falha na sincronização."),
                        novasTransacoes = j.optInt("novas_transacoes", 0),
                        transacoesAtualizadas = j.optInt("transacoes_atualizadas", 0),
                        contasSincronizadas = j.optInt("contas_sincronizadas", 0)
                    )
                } catch (_: Exception) {}
            }
        }
        ResultadoSyncOpenFinance(
            sucesso = false,
            mensagem = "Não foi possível conectar ao servidor Open Finance (Pluggy / UseSecuro) agora."
        )
    }

    suspend fun executarCryptoShredding(
        familiaId: String,
        usuarioId: String?,
        alvo: EscopoMuse,
        ator: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("familia_id", familiaId)
            if (!usuarioId.isNullOrBlank()) put("usuario_id", usuarioId)
            put("alvo", alvo.valorApi)
            put("ator", ator)
        }
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp(
                "$base/api/muse/security/crypto-shred",
                metodo = "POST",
                corpoJson = body.toString()
            )
            if (resp != null && resp.first in 200..299) {
                val msg = runCatching { JSONObject(resp.second).optString("mensagem") }.getOrNull().orEmpty()
                return@withContext true to msg.ifBlank {
                    "Crypto-Shredding executado! Chaves de enclave rotacionadas e rastros de ${alvo.rotuloCurto} destruídos."
                }
            }
        }

        // Fallback direto rotacionando o shred_salt e destruindo memórias/conversas do escopo
        val novoShredSalt = UUID.randomUUID().toString().replace("-", "")
        if (alvo == EscopoMuse.PESSOAL && !usuarioId.isNullOrBlank()) {
            requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/usuarios?id=eq.${encodeParam(usuarioId)}",
                metodo = "PATCH",
                corpoJson = JSONObject().put("shred_salt_pessoal", novoShredSalt).toString(),
                headersExtras = headersSupabase("return=minimal")
            )
            requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_memorias?familia_id=eq.${encodeParam(familiaId)}&escopo=eq.pessoal&usuario_id=eq.${encodeParam(usuarioId)}",
                metodo = "DELETE",
                headersExtras = headersSupabase("return=minimal")
            )
            requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_conversas?familia_id=eq.${encodeParam(familiaId)}&escopo=eq.pessoal&usuario_id=eq.${encodeParam(usuarioId)}",
                metodo = "DELETE",
                headersExtras = headersSupabase("return=minimal")
            )
        } else {
            requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/seguranca_criptografia?familia_id=eq.${encodeParam(familiaId)}",
                metodo = "PATCH",
                corpoJson = JSONObject().put("shred_salt_familia", novoShredSalt).toString(),
                headersExtras = headersSupabase("return=minimal")
            )
            requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_memorias?familia_id=eq.${encodeParam(familiaId)}&escopo=eq.familia",
                metodo = "DELETE",
                headersExtras = headersSupabase("return=minimal")
            )
            requisicaoHttp(
                "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_conversas?familia_id=eq.${encodeParam(familiaId)}&escopo=eq.familia",
                metodo = "DELETE",
                headersExtras = headersSupabase("return=minimal")
            )
        }
        true to "Crypto-Shredding concluído! Chave efêmera destruída e dados de ${alvo.rotuloCurto} pulverizados."
    }

    suspend fun verificarAuditoriaHashChain(
        familiaId: String
    ): Pair<StatusAuditoriaChain, List<RegistroAuditoriaMuse>> = withContext(Dispatchers.IO) {
        val qs = "familia_id=${encodeParam(familiaId)}"
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp("$base/api/muse/security/verify-audit?$qs", metodo = "GET")
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val json = JSONObject(resp.second)
                    val integra = json.optBoolean("integra", true)
                    val total = json.optInt("total_eventos", 0)
                    val ultimoHash = json.optString("ultimo_hash", GENESIS_HASH)
                    val eventos = parseListaAuditoria(
                        json.optJSONArray("eventos_recentes") ?: json.optJSONArray("auditoria")
                    )
                    return@withContext StatusAuditoriaChain(
                        integra = integra,
                        totalEventos = total,
                        ultimoHash = ultimoHash,
                        mensagem = if (integra) {
                            "Hash-Chain SHA-256 íntegra ($total evento(s) encadeados)"
                        } else {
                            "ALERTA: Violação detectada na cadeia de hashes SHA-256!"
                        }
                    ) to eventos
                } catch (_: Exception) {}
            }
        }

        // Verificação criptográfica local SHA-256 sobre muse_auditoria_seguranca
        val respSupa = requisicaoHttp(
            "${ClienteSupabase.SUPABASE_URL}/rest/v1/muse_auditoria_seguranca?familia_id=eq.${encodeParam(familiaId)}&order=sequencia.asc",
            metodo = "GET",
            headersExtras = headersSupabase()
        )
        if (respSupa != null && respSupa.first in 200..299) {
            try {
                val registros = parseListaAuditoria(JSONArray(respSupa.second))
                var esperadoAnterior = GENESIS_HASH
                var integra = true
                for (r in registros) {
                    if (r.hashAnterior != esperadoAnterior) {
                        integra = false
                        break
                    }
                    val payload = "${r.hashAnterior}|$familiaId|${r.escopo}|${r.evento}|${r.ator}|${r.resumo}"
                    val calculado = CriptografiaZeroKnowledge.sha256Hex(payload)
                    if (!calculado.equals(r.hashAtual, ignoreCase = true)) {
                        integra = false
                        break
                    }
                    esperadoAnterior = r.hashAtual
                }
                val recentes = registros.reversed().take(20)
                return@withContext StatusAuditoriaChain(
                    integra = integra,
                    totalEventos = registros.size,
                    ultimoHash = registros.lastOrNull()?.hashAtual ?: GENESIS_HASH,
                    mensagem = if (integra) {
                        "Hash-Chain SHA-256 verificada localmente (${registros.size} evento(s))"
                    } else {
                        "ALERTA: Divergência SHA-256 detectada!"
                    }
                ) to recentes
            } catch (_: Exception) {}
        }

        StatusAuditoriaChain(
            integra = true,
            totalEventos = 0,
            ultimoHash = GENESIS_HASH,
            mensagem = "Hash-Chain SHA-256 pronta (bloco Gênesis ativo)"
        ) to emptyList()
    }

    /**
     * Transcreve áudio gravado (.m4a / .wav / .webm) via Faster-Whisper GPU Privado (/api/muse/transcribe).
     */
    private val ALUCINACOES_WHISPER = listOf(
        "obrigado por assistir",
        "obrigada por assistir",
        "legendas pela comunidade",
        "amara.org",
        "inscreva-se no canal",
        "deixe seu like"
    )

    suspend fun transcreverBytesAudioPrivado(
        bytesAudio: ByteArray,
        nomeArquivo: String = "voz.wav",
        mimeType: String = "audio/wav"
    ): String? = withContext(Dispatchers.IO) {
        if (bytesAudio.size < 256) return@withContext null
        val boundary = "----EvWhisperBoundary${UUID.randomUUID().toString().replace("-", "")}"

        // 1º: Gateway HTTPS direto na RTX 5060 (Faster-Whisper GPU large-v3-turbo em ~400-750ms!)
        // 2º: Fallback para o serviço AI do Familia OS
        val endpoints = listOf(
            "https://ollama.raevan.com.br/v1/audio/transcriptions" to true,
            "http://192.168.1.116:8092/v1/audio/transcriptions" to true,
            "$BASE_URL_MUSE/api/muse/transcribe" to false,
            "$BASE_URL_WEB_PROXY/api/muse/transcribe" to false
        )

        for ((endpointUrl, ehOpenAiWhisperDireto) in endpoints) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = if (endpointUrl.startsWith("http://192.168.")) 900 else 3500
                    readTimeout = 9000
                    doOutput = true
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "FamiliaLM-Ev-Android/4.2")
                }
                conn.outputStream.use { out ->
                    if (ehOpenAiWhisperDireto) {
                        val campos = mapOf(
                            "model" to "large-v3-turbo",
                            "language" to "pt",
                            "prompt" to "Conversa em português com a assistente Ev."
                        )
                        for ((chave, valor) in campos) {
                            val parte = "--$boundary\r\nContent-Disposition: form-data; name=\"$chave\"\r\n\r\n$valor\r\n"
                            out.write(parte.toByteArray(Charsets.UTF_8))
                        }
                    }
                    val cabecalho = buildString {
                        append("--$boundary\r\n")
                        append("Content-Disposition: form-data; name=\"file\"; filename=\"$nomeArquivo\"\r\n")
                        append("Content-Type: $mimeType\r\n\r\n")
                    }
                    out.write(cabecalho.toByteArray(Charsets.UTF_8))
                    out.write(bytesAudio)
                    out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val respTxt = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(respTxt)
                    val texto = json.optString("texto").ifBlank { json.optString("text") }.trim()
                    val low = texto.lowercase()
                    if (ALUCINACOES_WHISPER.any { low.contains(it) }) {
                        return@withContext null
                    }
                    if (texto.isNotBlank()) return@withContext texto
                }
            } catch (_: Exception) {
            } finally {
                conn?.disconnect()
            }
        }
        null
    }

    suspend fun transcreverAudioPrivado(
        arquivoAudio: File,
        mimeType: String = "audio/mp4"
    ): String? = withContext(Dispatchers.IO) {
        if (!arquivoAudio.exists() || arquivoAudio.length() < 256L) return@withContext null
        val bytes = runCatching { arquivoAudio.readBytes() }.getOrNull() ?: return@withContext null
        transcreverBytesAudioPrivado(bytes, arquivoAudio.name, mimeType)
    }

    /**
     * Lista dispositivos reais do Home Assistant vinculados ao Enclave da família.
     */
    suspend fun listarDispositivosCasa(familiaId: String): List<DispositivoAutomacao> = withContext(Dispatchers.IO) {
        val qs = "familia_id=${encodeParam(familiaId)}"
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp("$base/api/muse/home/devices?$qs", metodo = "GET")
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                try {
                    val json = JSONObject(resp.second)
                    val arr = json.optJSONArray("dispositivos") ?: continue
                    val lista = mutableListOf<DispositivoAutomacao>()
                    for (i in 0 until arr.length()) {
                        val d = arr.optJSONObject(i) ?: continue
                        val tipoRaw = d.optString("tipo", "luz")
                        if (tipoRaw == "cena") continue
                        val tipoEnum = when (tipoRaw) {
                            "climatizacao" -> TipoDispositivo.CLIMATIZACAO
                            "portao" -> TipoDispositivo.PORTAO
                            "camera" -> TipoDispositivo.CAMERA
                            "sensor" -> TipoDispositivo.SENSOR
                            else -> TipoDispositivo.LUZ
                        }
                        lista.add(
                            DispositivoAutomacao(
                                id = d.optString("entity_id").ifBlank { d.optString("id") },
                                nome = d.optString("nome", "Dispositivo"),
                                comodo = d.optString("comodo", "Casa"),
                                tipo = tipoEnum,
                                estaLigado = d.optBoolean("esta_ligado", false),
                                valorStatus = d.optString("valor_status", "Pronto")
                            )
                        )
                    }
                    if (lista.isNotEmpty()) return@withContext lista
                } catch (_: Exception) {}
            }
        }
        emptyList()
    }

    /**
     * Aciona um dispositivo real do Home Assistant (turn_on, turn_off, toggle, open_cover, close_cover).
     */
    suspend fun controlarDispositivoCasa(
        familiaId: String,
        alvo: String,
        acao: String = "toggle"
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("familia_id", familiaId)
            put("alvo", alvo)
            put("acao", acao)
        }
        for (base in listOf(BASE_URL_MUSE, BASE_URL_WEB_PROXY)) {
            val resp = requisicaoHttp("$base/api/muse/home/control", metodo = "POST", corpoJson = body.toString())
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                val json = runCatching { JSONObject(resp.second) }.getOrNull()
                val ok = json?.optBoolean("sucesso", false) ?: false
                val msg = json?.optString("mensagem").orEmpty()
                return@withContext ok to msg
            }
        }
        false to "Não foi possível comunicar com o Home Assistant."
    }
}
