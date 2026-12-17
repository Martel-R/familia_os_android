package br.com.raevan.familialm.dados.sessao

import android.content.Context
import android.content.SharedPreferences
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Cache local persistente + reativo em memória para o histórico de conversas e rascunhos da Ev.
 * Garante 0ms de carregamento ao abrir/trocar de tela, sincronia entre o Overlay Flutuante e o App,
 * e zero perda de mensagens caso o usuário mude de aba ou oscile a conexão.
 */
object CacheConversaEv {
    private const val PREFS_NAME = "familia_os_ev_conversa_cache_v1"
    private const val MAX_MENSAGENS_CACHE = 80

    @Volatile
    private var prefs: SharedPreferences? = null

    private val memoriaConversas = ConcurrentHashMap<String, List<MensagemMuse>>()
    private val memoriaRascunhos = ConcurrentHashMap<String, String>()

    private val _versaoAtualizacao = MutableStateFlow(0L)
    val versaoAtualizacao: StateFlow<Long> = _versaoAtualizacao.asStateFlow()

    fun inicializar(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun chaveEscopo(familiaId: String, escopo: EscopoMuse, usuarioId: String?): String {
        val fid = familiaId.ifBlank { GerenciadorSessao.DEFAULT_FAMILIA_ID }
        val uid = if (escopo == EscopoMuse.PESSOAL) (usuarioId?.ifBlank { "anon" } ?: "anon") else "familia"
        return "${fid}_${escopo.valorApi}_$uid"
    }

    fun obterConversas(familiaId: String, escopo: EscopoMuse, usuarioId: String?): List<MensagemMuse> {
        val chave = chaveEscopo(familiaId, escopo, usuarioId)
        memoriaConversas[chave]?.let { return it }

        val jsonStr = prefs?.getString("msgs_$chave", null) ?: return emptyList()
        val carregadas = desserializar(jsonStr)
        memoriaConversas[chave] = carregadas
        return carregadas
    }

    fun salvarConversas(
        familiaId: String,
        escopo: EscopoMuse,
        usuarioId: String?,
        mensagens: List<MensagemMuse>
    ) {
        val chave = chaveEscopo(familiaId, escopo, usuarioId)
        val recortadas = mensagens.takeLast(MAX_MENSAGENS_CACHE)
        memoriaConversas[chave] = recortadas
        prefs?.edit()?.putString("msgs_$chave", serializar(recortadas))?.apply()
        _versaoAtualizacao.value = System.currentTimeMillis()
    }

    fun adicionarMensagem(
        familiaId: String,
        escopo: EscopoMuse,
        usuarioId: String?,
        mensagem: MensagemMuse
    ): List<MensagemMuse> {
        val atuais = obterConversas(familiaId, escopo, usuarioId)
        val atualizadas = (atuais + mensagem).takeLast(MAX_MENSAGENS_CACHE)
        salvarConversas(familiaId, escopo, usuarioId, atualizadas)
        return atualizadas
    }

    /**
     * Mescla com segurança as conversas vindas do servidor:
     * - Se o servidor retornar vazio por falha/timeout temporário, preserva integralmente o histórico local.
     * - Se houver mensagens locais otimistas recém-enviadas ainda não refletidas, mantém ao final sem duplicar.
     */
    fun mesclarComServidor(
        familiaId: String,
        escopo: EscopoMuse,
        usuarioId: String?,
        remotas: List<MensagemMuse>
    ): List<MensagemMuse> {
        val locais = obterConversas(familiaId, escopo, usuarioId)
        if (remotas.isEmpty()) {
            return locais
        }
        if (locais.isEmpty()) {
            salvarConversas(familiaId, escopo, usuarioId, remotas)
            return remotas
        }

        // Verifica se as últimas mensagens locais otimistas ("u-..." / "a-...") já constam pelo conteúdo nas últimas remotas
        val caudaRemota = remotas.takeLast(8).map { "${it.papel}:${it.conteudo.trim()}" }.toSet()
        val pendentesLocais = locais.takeLast(4).filter { msgLocal ->
            (msgLocal.id.startsWith("u-") || msgLocal.id.startsWith("a-")) &&
                "${msgLocal.papel}:${msgLocal.conteudo.trim()}" !in caudaRemota
        }

        val mescladas = (remotas + pendentesLocais).takeLast(MAX_MENSAGENS_CACHE)
        salvarConversas(familiaId, escopo, usuarioId, mescladas)
        return mescladas
    }

    fun limparEscopo(familiaId: String, escopo: EscopoMuse, usuarioId: String?) {
        val chave = chaveEscopo(familiaId, escopo, usuarioId)
        memoriaConversas.remove(chave)
        memoriaRascunhos.remove(chave)
        prefs?.edit()?.remove("msgs_$chave")?.remove("draft_$chave")?.apply()
        _versaoAtualizacao.value = System.currentTimeMillis()
    }

    fun obterRascunho(familiaId: String, escopo: EscopoMuse, usuarioId: String?): String {
        val chave = chaveEscopo(familiaId, escopo, usuarioId)
        memoriaRascunhos[chave]?.let { return it }
        val salvo = prefs?.getString("draft_$chave", "") ?: ""
        memoriaRascunhos[chave] = salvo
        return salvo
    }

    fun salvarRascunho(familiaId: String, escopo: EscopoMuse, usuarioId: String?, texto: String) {
        val chave = chaveEscopo(familiaId, escopo, usuarioId)
        memoriaRascunhos[chave] = texto
        prefs?.edit()?.putString("draft_$chave", texto)?.apply()
    }

    private fun serializar(lista: List<MensagemMuse>): String {
        val arr = JSONArray()
        for (m in lista) {
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("escopo", m.escopo)
                    put("superficie", m.superficie)
                    put("papel", m.papel)
                    put("conteudo", m.conteudo)
                    put("criptografadoE2ee", m.criptografadoE2ee)
                    put("provedorIa", m.provedorIa ?: "")
                    put("piiMascarado", m.piiMascarado)
                    put("criadoEm", m.criadoEm)
                }
            )
        }
        return arr.toString()
    }

    private fun desserializar(jsonStr: String): List<MensagemMuse> {
        return try {
            val arr = JSONArray(jsonStr)
            val out = mutableListOf<MensagemMuse>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val conteudo = o.optString("conteudo", "")
                if (conteudo.isBlank()) continue
                out.add(
                    MensagemMuse(
                        id = o.optString("id", "local-$i"),
                        escopo = o.optString("escopo", "familia"),
                        superficie = o.optString("superficie", "android"),
                        papel = o.optString("papel", "assistant"),
                        conteudo = conteudo,
                        criptografadoE2ee = o.optBoolean("criptografadoE2ee", false),
                        provedorIa = o.optString("provedorIa").takeIf { it.isNotBlank() },
                        piiMascarado = o.optBoolean("piiMascarado", false),
                        criadoEm = o.optString("criadoEm", "")
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }
}
